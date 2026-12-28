package com.jagrosh.jmusicbot.audio;

import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.sedmelluq.discord.lavaplayer.track.DelegatedAudioTrack;
import com.sedmelluq.discord.lavaplayer.track.InternalAudioTrack;
import com.sedmelluq.discord.lavaplayer.track.playback.LocalAudioTrackExecutor;

/**
 * A song from a Spotify album or playlist. It is only looked up on YouTube once it starts,
 * so that queueing a long playlist doesn't run a search for every song at once.
 */
public class SpotifyTrack extends DelegatedAudioTrack
{
    private final SpotifySource source;
    
    public SpotifyTrack(AudioTrackInfo trackInfo, SpotifySource source)
    {
        super(trackInfo);
        this.source = source;
    }
    
    @Override
    public void process(LocalAudioTrackExecutor executor) throws Exception
    {
        processDelegate((InternalAudioTrack) source.findOnYoutube(trackInfo), executor);
    }
    
    @Override
    protected AudioTrack makeShallowClone()
    {
        return new SpotifyTrack(trackInfo, source);
    }
    
    @Override
    public AudioSourceManager getSourceManager()
    {
        return source;
    }
}
