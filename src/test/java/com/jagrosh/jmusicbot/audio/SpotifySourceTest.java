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

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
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
    
    private AudioTrack result(String title, long length)
    {
        AudioTrack track = mock(AudioTrack.class);
        when(track.getInfo()).thenReturn(new AudioTrackInfo(title, "Uploader", length, "id", false, "https://www.youtube.com/watch?v=id"));
        when(track.getDuration()).thenReturn(length);
        return track;
    }
    
    private void finds(String search, AudioTrack... tracks)
    {
        when(youtube.loadItem(any(), argThat(ref -> ref != null && ref.identifier.equals(search + ":Butthole Surfers Pepper"))))
                .thenReturn(new BasicAudioPlaylist("Search", List.of(tracks), null, true));
    }
    
    @Test
    public void prefersYoutubeMusic()
    {
        AudioTrack song = result("Pepper", 297000);
        finds("ytmsearch", result("Who Was in My Room Last Night?", 297000), song);
        finds("ytsearch", result("Butthole Surfers - Pepper", 297000));
        assertSame(song, load(TRACK, "https://open.spotify.com/track/1ng36571Iyov4HBxUClySn?si=946c0900e9064d45"));
        assertEquals(List.of("https://open.spotify.com/embed/track/1ng36571Iyov4HBxUClySn"), fetched);
    }
    
    @Test
    public void skipsLiveVersionsAndOtherLengths()
    {
        AudioTrack song = result("Butthole Surfers - PEPPER", 298000);
        finds("ytsearch", result("Butthole Surfers - Pepper", 250000),
                result("Butthole Surfers 'Pepper' 1996 live in studio", 298000), song);
        assertSame(song, load(TRACK, "spotify:track:1ng36571Iyov4HBxUClySn"));
    }
    
    @Test
    public void usesYoutubeWhenMusicSearchFails()
    {
        AudioTrack song = result("Butthole Surfers - Pepper", 298000);
        finds("ytsearch", song);
        when(youtube.loadItem(any(), argThat(ref -> ref != null && ref.identifier.startsWith("ytmsearch:"))))
                .thenThrow(new FriendlyException("refused", FriendlyException.Severity.SUSPICIOUS, null));
        assertSame(song, load(TRACK, "https://open.spotify.com/track/1ng36571Iyov4HBxUClySn"));
    }
    
    @Test
    public void fallsBackToFirstResultThatIsNotAnotherVersion()
    {
        AudioTrack video = result("Pepper (Official Video)", 400000);
        finds("ytsearch", result("Pepper (Live)", 500000), video);
        assertSame(video, load(TRACK, "https://open.spotify.com/track/1ng36571Iyov4HBxUClySn"));
    }
    
    @Test
    public void keepsLiveVersionWhenThatIsTheSong()
    {
        AudioTrack live = result("Pepper (Live)", 297000);
        when(youtube.loadItem(any(), any())).thenReturn(new BasicAudioPlaylist("Search", List.of(live), null, true));
        assertSame(live, source(TRACK).findOnYoutube(
                new AudioTrackInfo("Pepper - Live", "Butthole Surfers", 297000, "x", false, "x")));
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
