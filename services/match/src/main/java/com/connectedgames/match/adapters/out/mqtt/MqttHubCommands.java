package com.connectedgames.match.adapters.out.mqtt;

import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.support.MessageBuilder;

import com.connectedgames.match.application.port.out.CommandNotSentException;
import com.connectedgames.match.application.port.out.HubCommands;
import com.connectedgames.match.application.port.out.SeatCommand;

import tools.jackson.databind.json.JsonMapper;

public class MqttHubCommands implements HubCommands {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SOURCE = "APP";

    private record CommandMessage(String commandId, String type, String source, Object payload) {}
    private record JoinPayload(String side, String participantId, String displayName, String joinCode) {}
    private record LeavePayload(String participantId) {}

    private final MessageChannel channel;

    public MqttHubCommands(MessageChannel channel) {
        this.channel = channel;
    }

    @Override
    public void send(SeatCommand command) {
        String topic = "venues/%s/tables/%s/commands".formatted(command.venueId().value(), command.tableId().value());
        boolean sent;
        try {
            sent = channel.send(MessageBuilder.withPayload(JSON.writeValueAsString(messageOf(command)))
                    .setHeader(MqttHeaders.TOPIC, topic)
                    .setHeader(MqttHeaders.QOS, 1)
                    .setHeader(MqttHeaders.RETAINED, false)
                    .build());
        } catch (MessagingException e) {
            throw new CommandNotSentException("The command " + command.commandId().value() + " was not sent", e);
        }
        if (!sent) {
            throw new CommandNotSentException("The command " + command.commandId().value() + " was not sent", null);
        }
    }

    private static CommandMessage messageOf(SeatCommand command) {
        String commandId = command.commandId().value().toString();
        String participantId = command.participantId().value();
        return switch (command) {
            case SeatCommand.JoinSide join -> new CommandMessage(commandId, "JoinSide", SOURCE,
                    new JoinPayload(join.side().name(), participantId, join.displayName().value(),
                            join.joinCode().value()));
            case SeatCommand.LeaveSide _ -> new CommandMessage(commandId, "LeaveSide", SOURCE,
                    new LeavePayload(participantId));
        };
    }
}
