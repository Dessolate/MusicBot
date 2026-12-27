package com.jagrosh.jmusicbot.slash;

import com.jagrosh.jdautilities.command.Command;
import com.jagrosh.jdautilities.command.CommandClient;
import com.jagrosh.jmusicbot.Bot;
import com.jagrosh.jmusicbot.audio.AudioHandler;
import com.jagrosh.jmusicbot.audio.QueuedTrack;
import com.jagrosh.jmusicbot.commands.AdminCommand;
import com.jagrosh.jmusicbot.commands.DJCommand;
import com.jagrosh.jmusicbot.settings.QueueType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Offers every prefix command as a slash command too, so Discord lists them and
 * completes their options as people type. A slash command only turns its options into
 * the text that would follow the prefix command, then runs that same command.
 */
public class SlashCommands extends ListenerAdapter
{
    private final static Logger LOG = LoggerFactory.getLogger(SlashCommands.class);
    
    // running code on the host from a menu entry is not worth the risk of a slip
    private final static Set<String> PREFIX_ONLY = Set.of("eval");
    // these wait for a website or for Discord before they reply
    private final static Set<String> SLOW = Set.of("about", "lyrics", "setavatar", "setname");
    
    // their options are different ways to give the same thing
    private final static Set<String> ONE_OPTION = Set.of("play", "playnext", "setavatar");
    
    // option names with a special meaning; all others are passed on as typed
    private final static String CLEAR = "clear";
    private final static String PLAYLIST = "playlist";
    private final static String POSITION = "position";
    private final static String FROM = "from";
    private final static String TO = "to";
    
    private final static String NONE = "NONE";
    private final static String ALL = "ALL";
    
    private final Bot bot;
    private final CommandClient client;
    
    public SlashCommands(Bot bot, CommandClient client)
    {
        this.bot = bot;
        this.client = client;
    }
    
    @Override
    public void onReady(ReadyEvent event)
    {
        event.getJDA().updateCommands().addCommands(buildCommands()).queue(
                list -> LOG.info("Registered " + list.size() + " slash commands"),
                error -> LOG.error("Could not register the slash commands; the prefix commands still work", error));
    }
    
    List<SlashCommandData> buildCommands()
    {
        return client.getCommands().stream()
                .filter(cmd -> !PREFIX_ONLY.contains(cmd.getName()))
                .map(SlashCommands::build)
                .collect(Collectors.toList());
    }
    
    private static SlashCommandData build(Command cmd)
    {
        SlashCommandData data = Commands.slash(cmd.getName(), cmd.getHelp()).setContexts(InteractionContextType.GUILD);
        // this only decides who sees the command in the list; the command itself checks who may use it
        if(cmd.isOwnerCommand())
            data.setDefaultPermissions(DefaultMemberPermissions.DISABLED);
        else if(cmd instanceof AdminCommand)
            data.setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER));
        
        switch(cmd.getName())
        {
            case "play":
                return data.addOptions(
                        text("song", "Song title or link (leave everything empty to unpause)", false),
                        text(PLAYLIST, "One of the bot's saved playlists", false).setAutoComplete(true),
                        new OptionData(OptionType.ATTACHMENT, "file", "An audio file to play"));
            case "playnext":
                return data.addOptions(
                        text("song", "Song title or link", false),
                        new OptionData(OptionType.ATTACHMENT, "file", "An audio file to play"));
            case "search":
            case "scsearch":
                return data.addOptions(text("query", "What to search for", true));
            case "lyrics":
                return data.addOptions(text("song", "Song name (leave empty for the current song)", false));
            case "queue":
                return data.addOptions(new OptionData(OptionType.INTEGER, "page", "Page number").setMinValue(1));
            case "remove":
                return data.addOptions(text(POSITION, "Song to remove, or ALL for all of yours", true).setAutoComplete(true));
            case "skipto":
                return data.addOptions(queuePosition(POSITION, "Song to skip to"));
            case "movetrack":
                return data.addOptions(queuePosition(FROM, "Song to move"), queuePosition(TO, "Position to move it to"));
            case "seek":
                return data.addOptions(text("time", "Time to go to, such as 1:30, or +30 or -30 to jump", true));
            case "forceremove":
                return data.addOptions(new OptionData(OptionType.USER, "user", "Whose songs to remove", true));
            case "repeat":
                return data.addOptions(text("mode", "Repeat mode (leave empty to switch between off and all)", false)
                        .addChoice("off", "off").addChoice("all", "all").addChoice("single", "single"));
            case "volume":
                return data.addOptions(new OptionData(OptionType.INTEGER, "level", "New volume (leave empty to see the current one)")
                        .setRequiredRange(0, 150));
            case "prefix":
                return data.addOptions(text("prefix", "The new prefix, or NONE to remove it", true));
            case "queuetype":
                OptionData type = text("type", "New queue type (leave empty to see the current one)", false);
                QueueType.getNames().forEach(name -> type.addChoice(name.toLowerCase(Locale.ROOT), name));
                return data.addOptions(type);
            case "setdj":
                return data.addOptions(new OptionData(OptionType.ROLE, "role", "The DJ role"), clear("Remove the DJ role"));
            case "settc":
                return data.addOptions(new OptionData(OptionType.CHANNEL, "channel", "The only channel for music commands")
                        .setChannelTypes(ChannelType.TEXT), clear("Allow music commands in any channel"));
            case "setvc":
                return data.addOptions(new OptionData(OptionType.CHANNEL, "channel", "The only voice channel for music")
                        .setChannelTypes(ChannelType.VOICE), clear("Allow music in any voice channel"));
            case "setskip":
                return data.addOptions(new OptionData(OptionType.INTEGER, "percent", "Share of listeners who must vote to skip", true)
                        .setRequiredRange(0, 100));
            case "autoplaylist":
                return data.addOptions(text(PLAYLIST, "The default playlist", false).setAutoComplete(true),
                        clear("Remove the default playlist"));
            case "playlist":
                return data.addSubcommands(
                        new SubcommandData("all", "lists all available playlists"),
                        new SubcommandData("make", "makes a new playlist").addOptions(text("name", "Name of the new playlist", true)),
                        new SubcommandData("delete", "deletes an existing playlist")
                                .addOptions(text(PLAYLIST, "The playlist to delete", true).setAutoComplete(true)),
                        new SubcommandData("append", "adds songs to an existing playlist")
                                .addOptions(text(PLAYLIST, "The playlist to add to", true).setAutoComplete(true),
                                        text("links", "One or more links, separated by |", true)),
                        new SubcommandData("setdefault", "sets the default playlist for the server")
                                .addOptions(text(PLAYLIST, "The default playlist", false).setAutoComplete(true),
                                        clear("Remove the default playlist")));
            case "setavatar":
                return data.addOptions(text("url", "Link to an image", false),
                        new OptionData(OptionType.ATTACHMENT, "file", "An image"));
            case "setgame":
                return data.addSubcommands(
                        new SubcommandData("playing", "shows the bot as playing something")
                                .addOptions(text("title", "What to show (leave empty to show nothing)", false)),
                        new SubcommandData("listen", "shows the bot as listening to something")
                                .addOptions(text("title", "What to show", true)),
                        new SubcommandData("watch", "shows the bot as watching something")
                                .addOptions(text("title", "What to show", true)),
                        new SubcommandData("stream", "shows the bot as streaming on Twitch")
                                .addOptions(text("username", "Twitch username", true), text("game", "What to show", true)));
            case "setname":
                return data.addOptions(text("name", "The bot's new name", true));
            case "setstatus":
                return data.addOptions(text("status", "The status to show", true)
                        .addChoice("online", "online").addChoice("idle", "idle")
                        .addChoice("do not disturb", "dnd").addChoice("invisible", "invisible"));
            default:
                // a command added later still works, with one plain text field
                return cmd.getArguments() == null ? data : data.addOptions(text("input", cmd.getArguments(), false));
        }
    }
    
    private static OptionData text(String name, String description, boolean required)
    {
        return new OptionData(OptionType.STRING, name, description, required);
    }
    
    private static OptionData queuePosition(String name, String description)
    {
        return new OptionData(OptionType.INTEGER, name, description, true, true).setMinValue(1);
    }
    
    private static OptionData clear(String description)
    {
        return new OptionData(OptionType.BOOLEAN, CLEAR, description);
    }
    
    /** Builds the text that would follow the prefix command. */
    static String toArgs(Command cmd, String subcommand, List<OptionMapping> given)
    {
        // people can fill in options in any order, but the commands expect the order they are listed in
        SlashCommandData data = build(cmd);
        List<OptionData> declared = subcommand == null ? data.getOptions() : data.getSubcommands().stream()
                .filter(sub -> sub.getName().equals(subcommand)).findFirst().orElseThrow().getOptions();
        List<String> order = declared.stream().map(OptionData::getName).collect(Collectors.toList());
        List<OptionMapping> options = new ArrayList<>(given);
        options.sort(Comparator.comparingInt(option -> order.indexOf(option.getName())));
        
        List<String> parts = new ArrayList<>();
        if(subcommand != null)
            parts.add(subcommand);
        for(OptionMapping option : options)
        {
            if(option.getName().equals(CLEAR))
            {
                if(option.getAsBoolean())
                    return subcommand == null ? NONE : subcommand + " " + NONE;
            }
            else if(option.getType() == OptionType.ATTACHMENT)
                parts.add(option.getAsAttachment().getUrl());
            else if(option.getType() == OptionType.USER || option.getType() == OptionType.ROLE || option.getType() == OptionType.CHANNEL)
                parts.add(option.getAsString()); // the id, which the commands look up exactly
            else if(cmd.getName().equals("play") && option.getName().equals(PLAYLIST))
                parts.add("playlist " + option.getAsString());
            else
                parts.add(option.getAsString().trim());
        }
        return String.join(" ", parts);
    }
    
    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event)
    {
        Command cmd = client.getCommands().stream().filter(c -> c.getName().equals(event.getName())).findFirst().orElse(null);
        if(cmd == null || event.getGuild() == null)
        {
            event.reply("That command is not available here.").setEphemeral(true).queue();
            return;
        }
        if(ONE_OPTION.contains(cmd.getName()) && event.getOptions().size() > 1)
        {
            event.reply(client.getError() + " Please fill in only one of the options.").setEphemeral(true).queue();
            return;
        }
        
        SlashEvent slashEvent = new SlashEvent(event, toArgs(cmd, event.getSubcommandName(), event.getOptions()), client);
        try
        {
            // the prefix commands ignore people without access, but a slash command must always answer
            if(cmd.isOwnerCommand() && !slashEvent.isOwner())
                slashEvent.replyError("Only the bot's owner can use that command!");
            else if(cmd.getCategory() != null && !cmd.getCategory().test(slashEvent))
                slashEvent.replyError(cmd instanceof DJCommand ? "Only DJs can use that command!" 
                        : "You need the Manage Server permission to use that command!");
            else
            {
                if(SLOW.contains(cmd.getName()))
                    slashEvent.defer();
                cmd.run(slashEvent);
                if(!slashEvent.hasResponded())
                    slashEvent.reply("Done.");
            }
        }
        catch(RuntimeException ex)
        {
            LOG.error("The slash command /" + event.getFullCommandName() + " failed", ex);
            slashEvent.replyError("Something went wrong while running that command.");
        }
    }
    
    @Override
    public void onCommandAutoCompleteInteraction(CommandAutoCompleteInteractionEvent event)
    {
        String typed = event.getFocusedOption().getValue();
        List<Choice> choices;
        switch(event.getFocusedOption().getName())
        {
            case PLAYLIST:
                choices = playlistChoices(typed);
                break;
            case POSITION:
            case FROM:
            case TO:
                choices = queueChoices(event.getGuild(), typed, event.getName().equals("remove"));
                break;
            default:
                choices = Collections.emptyList();
        }
        event.replyChoices(choices).queue();
    }
    
    private List<Choice> playlistChoices(String typed)
    {
        List<String> names = bot.getPlaylistLoader().folderExists() ? bot.getPlaylistLoader().getPlaylistNames() : null;
        if(names == null)
            return Collections.emptyList();
        return names.stream()
                .filter(name -> name.length() <= Choice.MAX_STRING_VALUE_LENGTH && contains(name, typed))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .limit(OptionData.MAX_CHOICES)
                .map(name -> new Choice(name, name))
                .collect(Collectors.toList());
    }
    
    private List<Choice> queueChoices(Guild guild, String typed, boolean asText)
    {
        List<Choice> choices = new ArrayList<>();
        AudioHandler handler = guild == null ? null : (AudioHandler) guild.getAudioManager().getSendingHandler();
        if(handler == null)
            return choices;
        List<QueuedTrack> queue = handler.getQueue().getList();
        if(asText && !queue.isEmpty() && contains(ALL, typed))
            choices.add(new Choice("ALL of my songs", ALL));
        for(int i = 0; i < queue.size() && choices.size() < OptionData.MAX_CHOICES; i++)
        {
            String position = Integer.toString(i + 1);
            String title = queue.get(i).getTrack().getInfo().title;
            if(!position.startsWith(typed) && !contains(title, typed))
                continue;
            String label = position + ". " + title;
            if(label.length() > Choice.MAX_NAME_LENGTH)
                label = label.substring(0, Choice.MAX_NAME_LENGTH - 3) + "...";
            choices.add(asText ? new Choice(label, position) : new Choice(label, i + 1));
        }
        return choices;
    }
    
    private static boolean contains(String text, String typed)
    {
        return text.toLowerCase(Locale.ROOT).contains(typed.trim().toLowerCase(Locale.ROOT));
    }
}
