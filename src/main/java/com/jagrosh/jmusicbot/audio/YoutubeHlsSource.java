package com.jagrosh.jmusicbot.audio;

import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import dev.lavalink.youtube.YoutubeAudioSourceManager;
import dev.lavalink.youtube.clients.skeleton.Client;
import dev.lavalink.youtube.track.YoutubeAudioTrack;
import java.io.DataInput;

/**
 * YouTube source whose tracks play over HLS when they can. See {@link YoutubeHlsTrack}.
 */
public class YoutubeHlsSource extends YoutubeAudioSourceManager
{
    public YoutubeHlsSource(boolean allowSearch, Client... clients)
    {
        super(allowSearch, clients);
    }
    
    @Override
    public YoutubeAudioTrack buildAudioTrack(AudioTrackInfo trackInfo)
    {
        return new YoutubeHlsTrack(trackInfo, this);
    }
    
    @Override
    public AudioTrack decodeTrack(AudioTrackInfo trackInfo, DataInput input)
    {
        return new YoutubeHlsTrack(trackInfo, this);
    }
}
