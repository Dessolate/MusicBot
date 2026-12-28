package com.jagrosh.jmusicbot.audio;

import com.sedmelluq.discord.lavaplayer.container.adts.AdtsStreamProvider;
import com.sedmelluq.discord.lavaplayer.container.playlists.ExtendedM3uParser;
import com.sedmelluq.discord.lavaplayer.container.playlists.HlsStreamSegment;
import com.sedmelluq.discord.lavaplayer.container.playlists.HlsStreamSegmentParser;
import com.sedmelluq.discord.lavaplayer.tools.io.ChainedInputStream;
import com.sedmelluq.discord.lavaplayer.tools.io.HttpClientTools;
import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.sedmelluq.discord.lavaplayer.track.playback.AudioProcessingContext;
import com.sedmelluq.discord.lavaplayer.track.playback.LocalAudioTrackExecutor;
import dev.lavalink.youtube.track.YoutubeAudioTrack;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * YouTube track that plays the HLS version of a video, which is a list of short AAC segments.
 * On some plays YouTube refuses (403) everything past the first minute of the direct audio
 * links, which makes the whole track fail. The HLS segments of those same plays still work.
 * Videos without an HLS version play from the direct links, as youtube-source does by default.
 */
public class YoutubeHlsTrack extends YoutubeAudioTrack
{
    private final static Logger LOG = LoggerFactory.getLogger(YoutubeHlsTrack.class);
    private final static int SEGMENT_ATTEMPTS = 3;
    
    private final YoutubeHlsSource source;
    
    public YoutubeHlsTrack(AudioTrackInfo trackInfo, YoutubeHlsSource source)
    {
        super(trackInfo, source);
        this.source = source;
    }
    
    @Override
    public void process(LocalAudioTrackExecutor executor) throws Exception
    {
        VisionOsClient client = source.getClient(VisionOsClient.class);
        if(client!=null && !trackInfo.isStream)
        {
            try(HttpInterface http = source.getInterface())
            {
                Playback playback = null;
                try
                {
                    playback = new Playback(client, http, executor.getProcessingContext());
                }
                catch(Exception ex)
                {
                    if(Thread.currentThread().isInterrupted())
                        throw ex;
                    LOG.warn("No HLS audio for {}, using the direct links instead: {}", trackInfo.identifier, ex.toString());
                }
                if(playback!=null)
                {
                    try
                    {
                        executor.executeProcessingLoop(playback::play, playback::seek, true);
                    }
                    finally
                    {
                        playback.close();
                    }
                    return;
                }
            }
        }
        super.process(executor);
    }
    
    @Override
    protected AudioTrack makeShallowClone()
    {
        return new YoutubeHlsTrack(trackInfo, source);
    }
    
    /**
     * Picks the best audio playlist out of a master playlist.
     *
     * @param lines the lines of the master playlist
     * @return the playlist's URL, or null if there is no separate audio
     */
    static String selectAudioPlaylist(String[] lines)
    {
        String best = null;
        long bestScore = -1;
        for(String line : lines)
        {
            ExtendedM3uParser.Line parsed = ExtendedM3uParser.parseLine(line);
            if(!"EXT-X-MEDIA".equals(parsed.directiveName)
                    || !"AUDIO".equals(parsed.directiveArguments.get("TYPE"))
                    || parsed.directiveArguments.get("URI")==null)
                continue;
            // a dubbed video lists every language, and the original is the default one;
            // the group is YouTube's format number: 234 is 128 kbps, 233 is 48 kbps
            boolean isDefault = "YES".equals(parsed.directiveArguments.get("DEFAULT"));
            boolean isHighQuality = "234".equals(parsed.directiveArguments.get("GROUP-ID"));
            long score = (isDefault ? 2 : 0) + (isHighQuality ? 1 : 0);
            if(score>bestScore)
            {
                best = parsed.directiveArguments.get("URI");
                bestScore = score;
            }
        }
        return best;
    }
    
    /**
     * Gets the size of the ID3 tag that YouTube puts in front of the audio in each segment.
     *
     * @param segment the content of the segment
     * @return the number of bytes to skip
     */
    static int id3Length(byte[] segment)
    {
        if(segment.length<10 || segment[0]!='I' || segment[1]!='D' || segment[2]!='3')
            return 0;
        int size = (segment[6] & 0x7F) << 21 | (segment[7] & 0x7F) << 14 | (segment[8] & 0x7F) << 7 | (segment[9] & 0x7F);
        return Math.min(10 + size, segment.length);
    }
    
    private class Playback
    {
        private final VisionOsClient client;
        private final HttpInterface http;
        private final AudioProcessingContext context;
        private List<HlsStreamSegment> segments;
        private AdtsStreamProvider decoder;
        private int nextSegment = 0;
        private byte[] firstSegment;
        
        private Playback(VisionOsClient client, HttpInterface http, AudioProcessingContext context) throws Exception
        {
            this.client = client;
            this.http = http;
            this.context = context;
            this.segments = loadSegments();
            // checked up front, because the direct links can only take over before any audio is out
            this.firstSegment = download(segments.get(0));
            this.decoder = createDecoder();
        }
        
        private void play() throws InterruptedException
        {
            decoder.provideFrames();
        }
        
        private void seek(long position)
        {
            long start = 0;
            int index = 0;
            while(index<segments.size() && start + segments.get(index).duration<=position)
                start += segments.get(index++).duration;
            decoder.close();
            nextSegment = index;
            decoder = createDecoder();
            decoder.setInitialSeek(position, start);
        }
        
        private void close()
        {
            decoder.close();
        }
        
        private AdtsStreamProvider createDecoder()
        {
            return new AdtsStreamProvider(new ChainedInputStream(this::openNextSegment), context);
        }
        
        private InputStream openNextSegment() throws IOException
        {
            if(nextSegment>=segments.size())
                return null;
            int index = nextSegment++;
            byte[] data = index==0 && firstSegment!=null ? firstSegment : downloadWithRetry(index);
            firstSegment = null;
            int tag = id3Length(data);
            return new ByteArrayInputStream(data, tag, data.length - tag);
        }
        
        private byte[] downloadWithRetry(int index) throws IOException
        {
            for(int attempt = 1; ; attempt++)
            {
                try
                {
                    return download(segments.get(index));
                }
                catch(IOException ex)
                {
                    if(attempt==SEGMENT_ATTEMPTS || Thread.currentThread().isInterrupted())
                        throw ex;
                    LOG.debug("Segment {} of {} failed, getting new links", index, trackInfo.identifier, ex);
                    // links expire after some hours, which a long pause can outlast
                    refreshSegments();
                }
            }
        }
        
        private byte[] download(HlsStreamSegment segment) throws IOException
        {
            try(CloseableHttpResponse response = http.execute(new HttpGet(segment.url)))
            {
                HttpClientTools.assertSuccessWithContent(response, "audio segment");
                return EntityUtils.toByteArray(response.getEntity());
            }
        }
        
        private void refreshSegments()
        {
            try
            {
                List<HlsStreamSegment> fresh = loadSegments();
                if(fresh.size()==segments.size())
                    segments = fresh;
            }
            catch(Exception ex)
            {
                LOG.debug("Could not get new links for {}", trackInfo.identifier, ex);
            }
        }
        
        private List<HlsStreamSegment> loadSegments() throws Exception
        {
            String manifest = client.loadHlsManifestUrl(source, http, trackInfo.identifier);
            if(manifest==null)
                throw new IOException("YouTube listed no HLS version");
            String playlist = selectAudioPlaylist(HttpClientTools.fetchResponseLines(http, new HttpGet(manifest), "HLS manifest"));
            if(playlist==null)
                throw new IOException("The HLS version has no separate audio");
            List<HlsStreamSegment> loaded = HlsStreamSegmentParser.parseFromUrl(http, playlist);
            if(loaded.isEmpty() || loaded.stream().anyMatch(s -> s.duration==null))
                throw new IOException("The HLS audio playlist is incomplete");
            return loaded;
        }
    }
}
