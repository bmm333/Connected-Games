package com.connectedgames.match.infrastructure;

import com.connectedgames.match.adapters.out.sns.SnsMatchCompletedPublisher;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.services.sns.SnsClient;

/**
 *  MatchCompleted goes to SNS instead of broker. Events of hub still come by MQTT.
 * */
@Configuration
@Profile("aws")
class AwsConfiguration{

    @Bean
    MatchCompletedPublisher matchCompletedPublisher(SnsClient sns,@Value("${match.completed.topic-arn}")String topicArn){
        return new SnsMatchCompletedPublisher(sns,topicArn);
    }
}
