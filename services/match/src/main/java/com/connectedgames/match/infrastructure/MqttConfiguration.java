package com.connectedgames.match.infrastructure;

import com.connectedgames.match.adapters.in.mqtt.HubPresenceListener;
import com.connectedgames.match.adapters.in.mqtt.HubStatusListener;
import com.connectedgames.match.adapters.in.mqtt.MatchEventListener;
import com.connectedgames.match.adapters.in.mqtt.SeatReplyListener;
import com.connectedgames.match.adapters.out.mqtt.MqttAckPublisher;
import com.connectedgames.match.adapters.out.mqtt.MqttHubCommands;
import com.connectedgames.match.adapters.out.mqtt.MqttMatchCompletedPublisher;
import com.connectedgames.match.application.port.in.AcknowledgeEventUseCase;
import com.connectedgames.match.application.port.in.RecordHubPresenceUseCase;
import com.connectedgames.match.application.port.in.RecordHubStatusUseCase;
import com.connectedgames.match.application.port.in.RecordMatchEventUseCase;
import com.connectedgames.match.application.port.in.RecordSeatReplyUseCase;
import com.connectedgames.match.application.port.out.AckPublisher;
import com.connectedgames.match.application.port.out.HubCommands;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory;
import org.springframework.integration.mqtt.core.MqttPahoClientFactory;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.integration.mqtt.outbound.MqttPahoMessageHandler;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;

import java.util.UUID;

@Configuration
class MqttConfiguration {

    static final String EVENTS_TOPIC = "venues/+/tables/+/matches/+/events";
    // All the copies are in the group "match": the broker gives each event to one of them, not to all.
    static final String SHARED_EVENTS_TOPIC = "$share/match/" + EVENTS_TOPIC;
    static final String PRESENCE_TOPIC = "venues/+/hub/presence";
    static final String SHARED_REPLIES_TOPIC = "$share/match/venues/+/hub/replies";
    static final String SHARED_STATUS_TOPIC = "$share/match/venues/+/hub/status";
    static final int MAX_IN_FLIGHT = 100;

    // A new id at every start: two copies with the same id would throw each other off the broker.
    private final String copy = UUID.randomUUID().toString();

    @Bean
    MqttPahoClientFactory mqttClientFactory(@Value("${match.mqtt.url}") String url) {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setServerURIs(new String[]{url});
        // Clean session: with a new id at every start nobody could take an old session back, it would only fill the broker.
        // Nothing is lost while the service is down: the hub sends an event again until it gets the ack (ADR010).
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);
        options.setMaxInflight(MAX_IN_FLIGHT);
        DefaultMqttPahoClientFactory factory = new DefaultMqttPahoClientFactory();
        factory.setConnectionOptions(options);
        return factory;
    }

    // ---- events in: broker -> channel -> listener

    @Bean
    MessageChannel matchEventsIn() {
        return new DirectChannel();
    }

    @Bean
    MqttPahoMessageDrivenChannelAdapter matchEventsAdapter(MqttPahoClientFactory factory) {
        MqttPahoMessageDrivenChannelAdapter adapter =
                new MqttPahoMessageDrivenChannelAdapter("match-in-" + copy, factory, SHARED_EVENTS_TOPIC);
        adapter.setQos(1);
        adapter.setOutputChannel(matchEventsIn());
        return adapter;
    }

    @Bean
    MatchEventListener matchEventListener(RecordMatchEventUseCase record, AcknowledgeEventUseCase acknowledge) {
        return new MatchEventListener(record, acknowledge);
    }

    @Bean
    @ServiceActivator(inputChannel = "matchEventsIn")
    MessageHandler matchEventsHandler(MatchEventListener listener) {
        return message -> listener.onMessage(
                (String) message.getHeaders().get(MqttHeaders.RECEIVED_TOPIC), (String) message.getPayload());
    }

    @Bean
    MessageChannel hubPresenceIn() {
        return new DirectChannel();
    }

    @Bean
    MqttPahoMessageDrivenChannelAdapter hubPresenceAdapter(MqttPahoClientFactory factory) {
        MqttPahoMessageDrivenChannelAdapter adapter =
                new MqttPahoMessageDrivenChannelAdapter("match-presence-" + copy, factory, PRESENCE_TOPIC);
        adapter.setQos(1);
        adapter.setOutputChannel(hubPresenceIn());
        return adapter;
    }

    @Bean
    HubPresenceListener hubPresenceListener(RecordHubPresenceUseCase record) {
        return new HubPresenceListener(record);
    }

    @Bean
    @ServiceActivator(inputChannel = "hubPresenceIn")
    MessageHandler hubPresenceHandler(HubPresenceListener listener) {
        return message -> listener.onMessage(
                (String) message.getHeaders().get(MqttHeaders.RECEIVED_TOPIC), (String) message.getPayload());
    }

    @Bean
    MessageChannel seatRepliesIn() {
        return new DirectChannel();
    }

    @Bean
    MqttPahoMessageDrivenChannelAdapter seatRepliesAdapter(MqttPahoClientFactory factory) {
        MqttPahoMessageDrivenChannelAdapter adapter =
                new MqttPahoMessageDrivenChannelAdapter("match-replies-" + copy, factory, SHARED_REPLIES_TOPIC);
        adapter.setQos(1);
        adapter.setOutputChannel(seatRepliesIn());
        return adapter;
    }

    @Bean
    SeatReplyListener seatReplyListener(RecordSeatReplyUseCase record) {
        return new SeatReplyListener(record);
    }

    @Bean
    @ServiceActivator(inputChannel = "seatRepliesIn")
    MessageHandler seatRepliesHandler(SeatReplyListener listener) {
        return message -> listener.onMessage(
                (String) message.getHeaders().get(MqttHeaders.RECEIVED_TOPIC), (String) message.getPayload());
    }

    @Bean
    MessageChannel hubStatusIn() {
        return new DirectChannel();
    }

    @Bean
    MqttPahoMessageDrivenChannelAdapter hubStatusAdapter(MqttPahoClientFactory factory) {
        MqttPahoMessageDrivenChannelAdapter adapter =
                new MqttPahoMessageDrivenChannelAdapter("match-status-" + copy, factory, SHARED_STATUS_TOPIC);
        adapter.setQos(1);
        adapter.setOutputChannel(hubStatusIn());
        return adapter;
    }

    @Bean
    HubStatusListener hubStatusListener(RecordHubStatusUseCase record) {
        return new HubStatusListener(record);
    }

    @Bean
    @ServiceActivator(inputChannel = "hubStatusIn")
    MessageHandler hubStatusHandler(HubStatusListener listener) {
        return message -> listener.onMessage(
                (String) message.getHeaders().get(MqttHeaders.RECEIVED_TOPIC), (String) message.getPayload());
    }

    // ---- messages out: acks and MatchCompleted -> channel -> broker. One connection, so one client id.

    @Bean
    MessageChannel matchOut() {
        return new DirectChannel();
    }

    @Bean
    @ServiceActivator(inputChannel = "matchOut")
    MessageHandler matchOutHandler(MqttPahoClientFactory factory) {
        MqttPahoMessageHandler handler = new MqttPahoMessageHandler("match-out-" + copy, factory);
        handler.setAsync(false);
        handler.setDefaultQos(1);
        return handler;
    }

    @Bean
    AckPublisher ackPublisher() {
        return new MqttAckPublisher(matchOut());
    }

    @Bean
    HubCommands hubCommands() {
        return new MqttHubCommands(matchOut());
    }

    // On AWS MatchCompleted goes to SNS (AwsConfiguration): the queues keep it while stats or tournament are down.
    @Bean
    @Profile("!aws")
    MatchCompletedPublisher matchCompletedPublisher() {
        return new MqttMatchCompletedPublisher(matchOut());
    }
}
