package com.jagrosh.jmusicbot.audio;

import org.junit.Test;

import static org.junit.Assert.*;

public class YoutubeHlsTrackTest
{
    private static String media(String type, String group, String isDefault, String uri)
    {
        return "#EXT-X-MEDIA:URI=\"" + uri + "\",TYPE=" + type + ",GROUP-ID=\"" + group + "\",NAME=\"Default\",DEFAULT=" + isDefault + ",AUTOSELECT=YES";
    }
    
    @Test
    public void picksHighQualityAudio()
    {
        assertEquals("https://a/high", YoutubeHlsTrack.selectAudioPlaylist(new String[]{"#EXTM3U",
            media("AUDIO", "234", "YES", "https://a/high"), media("AUDIO", "233", "YES", "https://a/low"),
            media("SUBTITLES", "vtt", "NO", "https://a/subs")}));
    }
    
    @Test
    public void prefersOriginalLanguageOverQuality()
    {
        assertEquals("https://a/original", YoutubeHlsTrack.selectAudioPlaylist(new String[]{"#EXTM3U",
            media("AUDIO", "234", "NO", "https://a/dub"), media("AUDIO", "233", "YES", "https://a/original")}));
    }
    
    @Test
    public void findsNoAudio()
    {
        assertNull(YoutubeHlsTrack.selectAudioPlaylist(new String[]{"#EXTM3U", media("SUBTITLES", "vtt", "NO", "https://a/subs")}));
    }
    
    @Test
    public void measuresId3Tag()
    {
        byte[] segment = new byte[100];
        segment[0] = 'I';
        segment[1] = 'D';
        segment[2] = '3';
        segment[9] = 63;
        assertEquals(73, YoutubeHlsTrack.id3Length(segment));
        assertEquals(0, YoutubeHlsTrack.id3Length(new byte[]{(byte)0xFF, (byte)0xF1, 0x50, (byte)0x80, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals(0, YoutubeHlsTrack.id3Length(new byte[0]));
    }
}
