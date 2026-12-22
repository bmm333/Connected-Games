package com.connectedgames.match.adapters.out.mqtt;

import com.connectedgames.match.adapters.out.json.MatchCompletedJson;
import com.connectedgames.match.application.port.out.MatchCompleted;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.MessageBuilder;

/** Tells stats and tournament that a match is closed: platform/matches/completed, on the broker. */
public class MqttMatchCompletedPublisher implements MatchCompletedPublisher {

    static final String TOPIC = "platform/matches/completed";

    private final MessageChannel channel;

    public MqttMatchCompletedPublisher(MessageChannel channel) {
        this.channel = channel;
    }

    @Override
    public void publish(MatchCompleted m) {
        // The handler is not async: when send returns without an exception the broker has answered the QoS 1 publish.
        boolean sent = channel.send(MessageBuilder.withPayload(MatchCompletedJson.write(m))
                .setHeader(MqttHeaders.TOPIC, TOPIC)
                .setHeader(MqttHeaders.QOS, 1)
                .setHeader(MqttHeaders.RETAINED, false)
                .build());
        if (!sent) {
            throw new IllegalStateException("The MatchCompleted of match " + m.matchId().value() + " was not sent");
        }
    }
}
