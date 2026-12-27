package com.jagrosh.jmusicbot.audio;

import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface;
import dev.lavalink.youtube.clients.ClientConfig;
import dev.lavalink.youtube.clients.ClientOptions;
import dev.lavalink.youtube.clients.skeleton.StreamingNonMusicClient;

/**
 * YouTube's Apple Vision Pro app. YouTube refuses audio downloads (403) from the clients
 * that youtube-source ships unless they send a proof-of-origin token. This client gets
 * plain audio links without a token, a player script or an account. The values match
 * yt-dlp's "visionos" client, so check there first if YouTube playback breaks again.
 */
public class VisionOsClient extends StreamingNonMusicClient
{
    private final static ClientConfig BASE_CONFIG = new ClientConfig()
            .withUserAgent("Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15")
            .withClientName("VISIONOS")
            .withClientField("clientVersion", "1.02")
            .withClientField("deviceMake", "Apple")
            .withClientField("deviceModel", "RealityDevice17,1")
            .withClientField("osName", "visionOS")
            .withClientField("osVersion", "26.5.23O471");
    
    private final ClientOptions options = new ClientOptions();
    
    public VisionOsClient()
    {
        // the other clients handle these
        options.setSearching(false);
        options.setPlaylistLoading(false);
    }
    
    @Override
    protected ClientConfig getBaseClientConfig(HttpInterface httpInterface)
    {
        return BASE_CONFIG.copy();
    }
    
    @Override
    public String getPlayerParams()
    {
        return null;
    }
    
    @Override
    public ClientOptions getOptions()
    {
        return options;
    }
    
    @Override
    public String getIdentifier()
    {
        return BASE_CONFIG.getName();
    }
    
    @Override
    public boolean requirePlayerScript()
    {
        return false;
    }
}
