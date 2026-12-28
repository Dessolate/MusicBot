package com.jagrosh.jmusicbot.audio;

import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioItem;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioReference;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.sedmelluq.discord.lavaplayer.track.BasicAudioPlaylist;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class SpotifySourceTest
{
    private final static String TRACK = "{\"type\":\"track\",\"name\":\"Pepper\",\"title\":\"Pepper\",\"uri\":\"spotify:track:1ng36571Iyov4HBxUClySn\","
            + "\"artists\":[{\"name\":\"Butthole Surfers\"}],\"duration\":297000}";
    private final static String PLAYLIST = "{\"type\":\"playlist\",\"name\":\"Mix\",\"trackList\":["
            + "{\"uri\":\"spotify:track:a1\",\"title\":\"One\",\"subtitle\":\"A,\u00A0B\",\"duration\":1000},"
            + "{\"uri\":\"spotify:episode:b2\",\"title\":\"Podcast\",\"subtitle\":\"C\",\"duration\":2000}]}";
    
    private final AudioSourceManager youtube = mock(AudioSourceManager.class);
    private final List<String> fetched = new ArrayList<>();
    
    private SpotifySource source(String entity)
    {
        return new SpotifySource(youtube)
        {
            @Override
            Document fetch(String url)
            {
                fetched.add(url);
                return Jsoup.parse("<script id=\"__NEXT_DATA__\" type=\"application/json\">{\"props\":{\"pageProps\":{\"state\":{\"data\":{\"entity\":"
                        + entity + "}}}}}</script>");
            }
        };
    }
    
    private AudioItem load(String entity, String link)
    {
        return source(entity).loadItem(null, new AudioReference(link, null));
    }
    
    private AudioTrack result(long length)
    {
        AudioTrack track = mock(AudioTrack.class);
        when(track.getDuration()).thenReturn(length);
        return track;
    }
    
    private void youtubeFinds(AudioTrack... tracks)
    {
        when(youtube.loadItem(any(), any())).thenReturn(new BasicAudioPlaylist("Search", List.of(tracks), null, true));
    }
    
    @Test
    public void playsSongOfMatchingLength()
    {
        AudioTrack live = result(400000), song = result(299000);
        youtubeFinds(live, song);
        
        assertSame(song, load(TRACK, "https://open.spotify.com/track/1ng36571Iyov4HBxUClySn?si=946c0900e9064d45"));
        assertEquals(List.of("https://open.spotify.com/embed/track/1ng36571Iyov4HBxUClySn"), fetched);
        ArgumentCaptor<AudioReference> search = ArgumentCaptor.forClass(AudioReference.class);
        verify(youtube).loadItem(any(), search.capture());
        assertEquals("ytsearch:Butthole Surfers Pepper", search.getValue().identifier);
    }
    
    @Test
    public void fallsBackToFirstResult()
    {
        AudioTrack first = result(400000);
        youtubeFinds(first, result(500000));
        assertSame(first, load(TRACK, "spotify:track:1ng36571Iyov4HBxUClySn"));
    }
    
    @Test
    public void queuesPlaylistWithoutSearching()
    {
        AudioPlaylist playlist = (AudioPlaylist) load(PLAYLIST, "https://open.spotify.com/intl-de/playlist/xyz");
        assertEquals("Mix", playlist.getName());
        assertEquals(1, playlist.getTracks().size());
        AudioTrackInfo info = playlist.getTracks().get(0).makeClone().getInfo();
        assertEquals("One", info.title);
        assertEquals("A, B", info.author);
        assertEquals("https://open.spotify.com/track/a1", info.uri);
        verifyNoInteractions(youtube);
    }
    
    @Test
    public void ignoresOtherLinks()
    {
        assertNull(load(TRACK, "https://www.youtube.com/watch?v=abc"));
        assertNull(load(TRACK, "spotify song"));
        assertTrue(fetched.isEmpty());
    }
    
    @Test
    public void explainsUnplayableLinks()
    {
        assertThrows(FriendlyException.class, () -> load(TRACK, "https://open.spotify.com/artist/abc"));
        assertThrows(FriendlyException.class, () -> load("null", "https://open.spotify.com/track/abc"));
        when(youtube.loadItem(any(), any())).thenReturn(AudioReference.NO_TRACK);
        assertThrows(FriendlyException.class, () -> load(TRACK, "https://open.spotify.com/track/abc"));
    }
}
