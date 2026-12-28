package com.jagrosh.jmusicbot.slash;

import com.jagrosh.jdautilities.command.CommandClient;
import com.jagrosh.jdautilities.command.CommandEvent;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.SelfUser;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;

/**
 * Lets the prefix commands run from a slash command unchanged. Everything a command
 * sends through a reply method answers the slash command, which Discord requires within
 * 3 seconds. Commands must therefore reply through this event, not through the channel.
 */
public class SlashEvent extends CommandEvent
{
    private final SlashCommandInteractionEvent slash;
    private final Message message;
    private boolean deferred = false;
    private boolean replied = false;
    
    public SlashEvent(SlashCommandInteractionEvent slash, String args, CommandClient client)
    {
        super(null, "/", args, client);
        this.slash = slash;
        // there is no message behind a slash command, so only these two calls have an answer
        this.message = (Message) Proxy.newProxyInstance(Message.class.getClassLoader(), new Class<?>[]{Message.class}, (proxy, method, params) -> 
        {
            switch(method.getName())
            {
                case "getAttachments": return Collections.emptyList();
                case "getTimeCreated": return slash.getTimeCreated();
                default: throw new UnsupportedOperationException("Slash commands have no message: " + method.getName());
            }
        });
    }
    
    /** Shows "thinking..." until the first reply. For commands that can take over 3 seconds. */
    public void defer()
    {
        deferred = true;
        slash.deferReply().queue();
    }
    
    public boolean hasResponded()
    {
        return deferred || replied;
    }
    
    private void send(MessageCreateData data, boolean onlyToUser, Consumer<Message> success, Consumer<Throwable> failure)
    {
        boolean first;
        synchronized(this)
        {
            first = !hasResponded();
            replied = true;
        }
        if(first)
            slash.reply(data).setEphemeral(onlyToUser).queue(hook -> 
            {
                if(success != null)
                    success.accept(hook.getCallbackResponse().getMessage());
            }, failure);
        else
            slash.getHook().sendMessage(data).setEphemeral(onlyToUser).queue(success, failure);
    }
    
    @Override
    public void reply(String message)
    {
        reply(message, (Consumer<Message>) null, null);
    }
    
    @Override
    public void reply(String message, Consumer<Message> success)
    {
        reply(message, success, null);
    }
    
    @Override
    public void reply(String message, Consumer<Message> success, Consumer<Throwable> failure)
    {
        // errors only matter to the person who used the command
        String error = getClient().getError();
        boolean isError = !error.isEmpty() && message.startsWith(error);
        List<String> parts = splitMessage(message);
        int count = Math.min(MAX_MESSAGES, parts.size());
        for(int i = 0; i < count; i++)
        {
            boolean last = i + 1 == count;
            send(MessageCreateData.fromContent(parts.get(i)), isError, last ? success : null, last ? failure : null);
        }
    }
    
    @Override
    public void reply(MessageEmbed embed)
    {
        reply(embed, null, null);
    }
    
    @Override
    public void reply(MessageEmbed embed, Consumer<Message> success)
    {
        reply(embed, success, null);
    }
    
    @Override
    public void reply(MessageEmbed embed, Consumer<Message> success, Consumer<Throwable> failure)
    {
        send(MessageCreateData.fromEmbeds(embed), false, success, failure);
    }
    
    @Override
    public void reply(MessageCreateData message)
    {
        send(message, false, null, null);
    }
    
    @Override
    public void reply(MessageCreateData message, Consumer<Message> success)
    {
        send(message, false, success, null);
    }
    
    @Override
    public void reply(MessageCreateData message, Consumer<Message> success, Consumer<Throwable> failure)
    {
        send(message, false, success, failure);
    }
    
    @Override
    public void reply(File file, String filename)
    {
        reply(MessageCreateData.fromFiles(FileUpload.fromData(file, filename)));
    }
    
    @Override
    public void reply(String message, File file, String filename)
    {
        reply(new MessageCreateBuilder().setContent(message).setFiles(FileUpload.fromData(file, filename)).build());
    }
    
    @Override
    public void replyFormatted(String format, Object... args)
    {
        reply(String.format(format, args));
    }
    
    @Override
    public void replyInDm(String message)
    {
        reply(message);
    }
    
    @Override
    public void linkId(Message message)
    {
        // replies are linked to the user's message so that they are deleted together; there is none here
    }
    
    @Override
    public Message getMessage()
    {
        return message;
    }
    
    @Override
    public boolean isOwner()
    {
        String id = getAuthor().getId();
        if(id.equals(getClient().getOwnerId()))
            return true;
        String[] coOwners = getClient().getCoOwnerIds();
        return coOwners != null && List.of(coOwners).contains(id);
    }
    
    @Override
    public SelfUser getSelfUser()
    {
        return getJDA().getSelfUser();
    }
    
    @Override
    public Member getSelfMember()
    {
        return getGuild().getSelfMember();
    }
    
    @Override
    public User getAuthor()
    {
        return slash.getUser();
    }
    
    @Override
    public Member getMember()
    {
        return slash.getMember();
    }
    
    @Override
    public Guild getGuild()
    {
        return slash.getGuild();
    }
    
    @Override
    public JDA getJDA()
    {
        return slash.getJDA();
    }
    
    @Override
    public MessageChannel getChannel()
    {
        return slash.getMessageChannel();
    }
    
    @Override
    public ChannelType getChannelType()
    {
        return slash.getChannelType();
    }
    
    @Override
    public boolean isFromType(ChannelType channelType)
    {
        return getChannelType() == channelType;
    }
    
    @Override
    public TextChannel getTextChannel()
    {
        return slash.getChannel().asTextChannel();
    }
    
    @Override
    public GuildMessageChannel getGuildChannel()
    {
        return slash.getGuildChannel();
    }
}
