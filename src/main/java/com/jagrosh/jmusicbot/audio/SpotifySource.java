package com.jagrosh.jmusicbot.audio;

import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException.Severity;
import com.sedmelluq.discord.lavaplayer.tools.JsonBrowser;
import com.sedmelluq.discord.lavaplayer.track.AudioItem;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioReference;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.sedmelluq.discord.lavaplayer.track.BasicAudioPlaylist;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plays Spotify links. Spotify's own audio is encrypted, so this reads the song names from
 * the public embed page (which needs no account or API key) and plays the matching YouTube songs.
 */
public class SpotifySource implements AudioSourceManager
{
    private final static Logger LOG = LoggerFactory.getLogger(SpotifySource.class);
    private final static Pattern LINK = Pattern.compile(
            "(?:https?://(?:open|play)\\.spotify\\.com/(?:intl-[\\w-]+/)?(?:embed/)?|spotify:)(\\w+)[/:]([A-Za-z0-9]+).*");
    private final static Pattern OTHER_VERSION = Pattern.compile(
            "\\b(?:live|cover|karaoke|instrumental|acoustic|remix|demo|nightcore|slowed|sped up|8d)\\b", Pattern.CASE_INSENSITIVE);
    private final static int TIMEOUT_MILLIS = 15000;
    private final static int RESULTS_TO_COMPARE = 5;
    private final static long LENGTH_TOLERANCE_MILLIS = 10000;
    
    private final AudioSourceManager youtube;
    private AudioPlayerManager manager;
    
    public SpotifySource(AudioSourceManager youtube)
    {
        this.youtube = youtube;
    }
    
    @Override
    public String getSourceName()
    {
        return "spotify";
    }
    
    @Override
    public AudioItem loadItem(AudioPlayerManager manager, AudioReference reference)
    {
        if(reference.identifier == null)
            return null;
        Matcher link = LINK.matcher(reference.identifier.trim());
        if(!link.matches())
            return null;
        this.manager = manager;
        String type = link.group(1);
        if(!type.equals("track") && !type.equals("album") && !type.equals("playlist"))
            throw new FriendlyException("Only Spotify songs, albums and playlists can be played.", Severity.COMMON, null);
        
        AudioItem item;
        try
        {
            item = parse(fetch("https://open.spotify.com/embed/" + type + "/" + link.group(2)));
        }
        catch(IOException | RuntimeException ex)
        {
            LOG.warn("Failed to read Spotify link {}", reference.identifier, ex);
            throw new FriendlyException("Couldn't read that Spotify link. It may be private or no longer exist.", Severity.COMMON, ex);
        }
        // a single song is matched now, so that a missing match is reported right away
        return item instanceof SpotifyTrack ? findOnYoutube(((SpotifyTrack) item).getInfo()) : item;
    }
    
    Document fetch(String url) throws IOException
    {
        return Jsoup.connect(url).userAgent("Mozilla/5.0").timeout(TIMEOUT_MILLIS).get();
    }
    
    AudioItem parse(Document page) throws IOException
    {
        Element data = page.selectFirst("script#__NEXT_DATA__");
        if(data == null)
            throw new IOException("No song data on the Spotify page");
        JsonBrowser entity = JsonBrowser.parse(data.data()).get("props").get("pageProps").get("state").get("data").get("entity");
        if(entity.isNull())
            throw new IOException("No song details in the Spotify page's data");
        
        if("track".equals(entity.get("type").text()))
        {
            String artists = entity.get("artists").values().stream()
                    .map(artist -> artist.get("name").text()).collect(Collectors.joining(", "));
            return createTrack(entity, artists);
        }
        
        List<AudioTrack> tracks = new ArrayList<>();
        for(JsonBrowser song : entity.get("trackList").values())
        {
            // playlists can also hold podcast episodes, which aren't on YouTube as songs
            if(song.get("uri").safeText().startsWith("spotify:track:"))
                tracks.add(createTrack(song, song.get("subtitle").safeText().replace('\u00A0', ' ')));
        }
        return new BasicAudioPlaylist(entity.get("name").text(), tracks, null, false);
    }
    
    private SpotifyTrack createTrack(JsonBrowser song, String artists) throws IOException
    {
        String title = song.get("title").text();
        String uri = song.get("uri").text();
        if(title == null || uri == null)
            throw new IOException("A song on the Spotify page has no title or link");
        String id = uri.substring(uri.lastIndexOf(':') + 1);
        return createTrack(new AudioTrackInfo(title, artists, song.get("duration").asLong(0), id, false, "https://open.spotify.com/track/" + id));
    }
    
    private SpotifyTrack createTrack(AudioTrackInfo info)
    {
        return new SpotifyTrack(info, this);
    }
    
    /**
     * Finds a Spotify song on YouTube. YouTube Music is tried first, since it has the released
     * recordings; plain YouTube often ranks live takes and music videos above them.
     */
    AudioTrack findOnYoutube(AudioTrackInfo song)
    {
        String query = song.author + " " + song.title;
        List<AudioTrack> musicResults;
        try
        {
            musicResults = search("ytmsearch:" + query);
        }
        catch(FriendlyException ex)
        {
            LOG.warn("YouTube Music search failed for '{}', using YouTube instead", query, ex);
            musicResults = List.of();
        }
        AudioTrack match = findRecording(musicResults, song);
        if(match != null)
            return match;
        
        List<AudioTrack> results = search("ytsearch:" + query);
        if(results.isEmpty())
            throw new FriendlyException("Couldn't find **" + song.title + "** by **" + song.author + "** on YouTube.", Severity.COMMON, null);
        match = findRecording(results, song);
        if(match != null)
            return match;
        return results.stream().filter(result -> !isOtherVersion(result, song)).findFirst().orElse(results.get(0));
    }
    
    private List<AudioTrack> search(String query)
    {
        AudioItem found = youtube.loadItem(manager, new AudioReference(query, null));
        return found instanceof AudioPlaylist ? ((AudioPlaylist) found).getTracks() : List.of();
    }
    
    /**
     * Returns the first result with the song's name and about its length that isn't another version of it.
     */
    private static AudioTrack findRecording(List<AudioTrack> results, AudioTrackInfo song)
    {
        // "Good Vibrations - Remastered 2001" and "Song (feat. X)" are usually listed under the name alone
        String name = simplify(song.title.split(" - | \\(", 2)[0]);
        return results.stream().limit(RESULTS_TO_COMPARE)
                .filter(result -> simplify(result.getInfo().title).contains(name))
                .filter(result -> Math.abs(result.getDuration() - song.length) <= LENGTH_TOLERANCE_MILLIS)
                .filter(result -> !isOtherVersion(result, song))
                .findFirst().orElse(null);
    }
    
    private static boolean isOtherVersion(AudioTrack result, AudioTrackInfo song)
    {
        Matcher version = OTHER_VERSION.matcher(result.getInfo().title);
        while(version.find())
        {
            if(!song.title.toLowerCase().contains(version.group().toLowerCase()))
                return true;
        }
        return false;
    }
    
    private static String simplify(String title)
    {
        return title.toLowerCase().replaceAll("[^\\p{L}\\p{N}]", "");
    }
    
    @Override
    public boolean isTrackEncodable(AudioTrack track)
    {
        return true;
    }
    
    @Override
    public void encodeTrack(AudioTrack track, DataOutput output)
    {
        // nothing beyond the track info is needed
    }
    
    @Override
    public AudioTrack decodeTrack(AudioTrackInfo trackInfo, DataInput input)
    {
        return createTrack(trackInfo);
    }
    
    @Override
    public void shutdown()
    {
        // the YouTube source is shut down by the player manager
    }
}
