package com.jagrosh.jmusicbot;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jagrosh.jdautilities.command.Command;
import com.jagrosh.jdautilities.command.CommandClient;
import com.jagrosh.jdautilities.commons.waiter.EventWaiter;
import com.jagrosh.jmusicbot.audio.AudioHandler;
import com.jagrosh.jmusicbot.audio.QueuedTrack;
import com.jagrosh.jmusicbot.playlist.PlaylistLoader;
import com.jagrosh.jmusicbot.queue.LinearQueue;
import com.jagrosh.jmusicbot.settings.RepeatMode;
import com.jagrosh.jmusicbot.settings.Settings;
import com.jagrosh.jmusicbot.settings.SettingsManager;
import com.jagrosh.jmusicbot.slash.SlashCommands;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.interactions.AutoCompleteQuery;
import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.managers.AudioManager;
import net.dv8tion.jda.api.requests.restaction.CommandListUpdateAction;
import net.dv8tion.jda.api.requests.restaction.interactions.AutoCompleteCallbackAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

public class SlashCommandsTest
{
    private final static long OWNER = 1L, SOMEONE = 2L;
    
    private final Bot bot = mock(Bot.class);
    private final SettingsManager settingsManager = mock(SettingsManager.class);
    private final Settings settings = mock(Settings.class);
    private final Guild guild = mock(Guild.class);
    private final Member member = mock(Member.class);
    private final ReplyCallbackAction reply = mock(ReplyCallbackAction.class);
    private CommandClient client;
    private SlashCommands slash;
    
    @Before
    public void setUp()
    {
        BotConfig config = mock(BotConfig.class);
        when(config.getAliases(anyString())).thenReturn(new String[0]);
        when(config.getPrefix()).thenReturn("!");
        when(config.getOwnerId()).thenReturn(OWNER);
        when(config.getSuccess()).thenReturn("OK");
        when(config.getWarning()).thenReturn("WARN");
        when(config.getError()).thenReturn("ERR");
        when(config.getStatus()).thenReturn(OnlineStatus.ONLINE);
        when(config.useEval()).thenReturn(true);
        when(bot.getConfig()).thenReturn(config);
        when(bot.getWaiter()).thenReturn(mock(EventWaiter.class));
        when(bot.getSettingsManager()).thenReturn(settingsManager);
        doReturn(settings).when(settingsManager).getSettings(any());
        when(reply.setEphemeral(anyBoolean())).thenReturn(reply);
        client = JMusicBot.createCommandClient(config, settingsManager, bot);
        slash = new SlashCommands(bot, client);
    }
    
    private SlashCommandInteractionEvent use(long userId, String name, String sub, OptionMapping... options)
    {
        User user = mock(User.class);
        when(user.getIdLong()).thenReturn(userId);
        when(user.getId()).thenReturn(Long.toString(userId));
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        MessageChannelUnion channel = mock(MessageChannelUnion.class);
        when(channel.asTextChannel()).thenReturn(mock(TextChannel.class));
        when(event.getName()).thenReturn(name);
        when(event.getSubcommandName()).thenReturn(sub);
        when(event.getFullCommandName()).thenReturn(name);
        when(event.getOptions()).thenReturn(Arrays.asList(options));
        when(event.getUser()).thenReturn(user);
        when(event.getMember()).thenReturn(member);
        when(event.getGuild()).thenReturn(guild);
        when(event.getChannel()).thenReturn(channel);
        when(event.getChannelType()).thenReturn(ChannelType.TEXT);
        when(event.reply(any(MessageCreateData.class))).thenReturn(reply);
        when(event.reply(anyString())).thenReturn(reply);
        slash.onSlashCommandInteraction(event);
        return event;
    }
    
    private static OptionMapping option(String name, OptionType type, Object value)
    {
        OptionMapping option = mock(OptionMapping.class);
        when(option.getName()).thenReturn(name);
        when(option.getType()).thenReturn(type);
        when(option.getAsString()).thenReturn(value.toString());
        if(type == OptionType.BOOLEAN)
            when(option.getAsBoolean()).thenReturn((Boolean) value);
        return option;
    }
    
    private static String answer(SlashCommandInteractionEvent event)
    {
        ArgumentCaptor<MessageCreateData> sent = ArgumentCaptor.forClass(MessageCreateData.class);
        verify(event).reply(sent.capture());
        return sent.getValue().getContent();
    }
    
    @Test
    @SuppressWarnings("unchecked")
    public void registersEveryCommandExceptEval()
    {
        JDA jda = mock(JDA.class);
        CommandListUpdateAction update = mock(CommandListUpdateAction.class);
        when(jda.updateCommands()).thenReturn(update);
        when(update.addCommands(any(Collection.class))).thenReturn(update);
        ReadyEvent ready = mock(ReadyEvent.class);
        when(ready.getJDA()).thenReturn(jda);
        slash.onReady(ready);
        
        ArgumentCaptor<Collection<CommandData>> sent = ArgumentCaptor.forClass(Collection.class);
        verify(update).addCommands(sent.capture());
        List<String> registered = sent.getValue().stream().map(CommandData::getName).sorted().collect(Collectors.toList());
        List<String> expected = client.getCommands().stream().map(Command::getName)
                .filter(name -> !name.equals("eval")).sorted().collect(Collectors.toList());
        assertEquals(expected, registered);
        assertTrue(registered.contains("play"));
        // builds the exact data sent to Discord
        sent.getValue().forEach(CommandData::toData);
        assertTrue("the command client must not register its own empty list", client.isManualUpsert());
    }
    
    @Test
    public void runsTheRealCommand()
    {
        String answer = answer(use(OWNER, "repeat", null, option("mode", OptionType.STRING, "single")));
        verify(settings).setRepeatMode(RepeatMode.SINGLE);
        assertTrue(answer, answer.startsWith("OK Repeat mode is now"));
        verify(reply).setEphemeral(false);
    }
    
    @Test
    public void refusesPeopleWithoutAccessAndOnlyTellsThem()
    {
        assertEquals("ERR Only DJs can use that command!",
                answer(use(SOMEONE, "repeat", null, option("mode", OptionType.STRING, "all"))));
        assertEquals("ERR Only the bot's owner can use that command!", answer(use(SOMEONE, "shutdown", null)));
        assertEquals("ERR You need the Manage Server permission to use that command!",
                answer(use(SOMEONE, "setskip", null, option("percent", OptionType.INTEGER, 5))));
        verify(settings, never()).setRepeatMode(any());
        verify(settings, never()).setSkipRatio(anyDouble());
        verify(bot, never()).shutdown();
        verify(reply, times(3)).setEphemeral(true);
        
        when(member.hasPermission(Permission.MANAGE_SERVER)).thenReturn(true);
        use(SOMEONE, "setskip", null, option("percent", OptionType.INTEGER, 5));
        verify(settings).setSkipRatio(0.05);
    }
    
    @Test
    public void clearOptionClearsTheSetting()
    {
        use(OWNER, "setdj", null, option("clear", OptionType.BOOLEAN, true));
        verify(settings).setDJRole(null);
    }
    
    @Test
    public void subcommandOptionsAreOrderedAsDeclared() throws Exception
    {
        PlaylistLoader loader = mock(PlaylistLoader.class);
        PlaylistLoader.Playlist playlist = mock(PlaylistLoader.Playlist.class);
        when(bot.getPlaylistLoader()).thenReturn(loader);
        when(loader.getPlaylist("mix")).thenReturn(playlist);
        when(playlist.getItems()).thenReturn(new ArrayList<>());
        use(OWNER, "playlist", "append", option("links", OptionType.STRING, "https://a | https://b"),
                option("playlist", OptionType.STRING, "mix"));
        verify(loader).writePlaylist("mix", "\r\nhttps://a\r\nhttps://b");
    }
    
    @Test
    public void suggestsQueuedSongs()
    {
        LinearQueue<QueuedTrack> queue = new LinearQueue<>(null);
        for(String title : List.of("First song", "Another one", "x".repeat(150)))
        {
            AudioTrack track = mock(AudioTrack.class);
            when(track.getInfo()).thenReturn(new AudioTrackInfo(title, "", 0, "", false, ""));
            QueuedTrack queued = mock(QueuedTrack.class);
            when(queued.getTrack()).thenReturn(track);
            queue.add(queued);
        }
        AudioHandler handler = mock(AudioHandler.class);
        doReturn(queue).when(handler).getQueue();
        AudioManager audio = mock(AudioManager.class);
        when(audio.getSendingHandler()).thenReturn(handler);
        when(guild.getAudioManager()).thenReturn(audio);
        
        assertEquals(List.of("ALL of my songs", "1. First song", "2. Another one", "3. " + "x".repeat(94) + "..."),
                suggestions("remove", "position", ""));
        assertEquals(List.of("2. Another one"), suggestions("skipto", "position", "ANOTH"));
        assertEquals(List.of("2. Another one"), suggestions("movetrack", "from", "2"));
    }
    
    @Test
    public void suggestsPlaylists()
    {
        PlaylistLoader loader = mock(PlaylistLoader.class);
        when(bot.getPlaylistLoader()).thenReturn(loader);
        assertEquals(List.of(), suggestions("play", "playlist", ""));
        when(loader.folderExists()).thenReturn(true);
        when(loader.getPlaylistNames()).thenReturn(List.of("rock", "Party", "partyhits"));
        assertEquals(List.of("Party", "partyhits"), suggestions("play", "playlist", "par"));
    }
    
    @SuppressWarnings("unchecked")
    private List<String> suggestions(String command, String option, String typed)
    {
        CommandAutoCompleteInteractionEvent event = mock(CommandAutoCompleteInteractionEvent.class);
        AutoCompleteQuery query = mock(AutoCompleteQuery.class);
        when(query.getName()).thenReturn(option);
        when(query.getValue()).thenReturn(typed);
        when(event.getName()).thenReturn(command);
        when(event.getGuild()).thenReturn(guild);
        when(event.getFocusedOption()).thenReturn(query);
        when(event.replyChoices(any(Collection.class))).thenReturn(mock(AutoCompleteCallbackAction.class));
        slash.onCommandAutoCompleteInteraction(event);
        ArgumentCaptor<Collection<Choice>> sent = ArgumentCaptor.forClass(Collection.class);
        verify(event).replyChoices(sent.capture());
        return sent.getValue().stream().map(Choice::getName).collect(Collectors.toList());
    }
}
