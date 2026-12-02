package com.connectedgames.tournament.infrastructure;

import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory;
import org.springframework.integration.mqtt.core.MqttPahoClientFactory;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;

import com.connectedgames.tournament.adapters.in.mqtt.MatchCompletedListener;
import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;



@Configuration
class MqttConfiguration {
    private static final String TOPIC = "platform/matches/completed";
    private static final String CLIENT_ID = "tournament-service-in";

    @Bean
    MqttPahoClientFactory mqttClientFactory(@Value("${tournament.mqtt.url}") String url){
        MqttConnectOptions options= new MqttConnectOptions();
        options.setServerURIs(new String[]{url});
        options.setCleanSession(false);
        options.setAutomaticReconnect(true);
        DefaultMqttPahoClientFactory factory = new DefaultMqttPahoClientFactory();
        factory.setConnectionOptions(options);
        return factory;
    }
    @Bean
    MessageChannel matchCompletedIn(){
        return new DirectChannel();
    }
    @Bean
    MqttPahoMessageDrivenChannelAdapter matchCompletedAdapter(MqttPahoClientFactory factory)
    {
        MqttPahoMessageDrivenChannelAdapter adapter= new MqttPahoMessageDrivenChannelAdapter(CLIENT_ID,factory,TOPIC);
        adapter.setQos(1);
        adapter.setQuiescentTimeout(2_000);
        adapter.setOutputChannel(matchCompletedIn());
        return adapter;
    }
    
    @Bean
    MatchCompletedListener matchCompletedListener(ApplyMatchCompletedUseCase matches) {
        return new MatchCompletedListener(matches);
    }

    @Bean
    @ServiceActivator(inputChannel = "matchCompletedIn")
    MessageHandler matchCompletedHandler(MatchCompletedListener listener) {
        return message -> listener.onMessage((String) message.getPayload());
    }
}
