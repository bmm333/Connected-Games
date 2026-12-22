package com.connectedgames.match;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.net.URI;
import java.util.Map;

/** SNS and SQS in a container (Moto), with fake keys: the tests never reach the real AWS. */
public final class Moto {

    public static final String REGION = "eu-central-1";
    public static final String KEY = "test";

    private Moto() {
    }

    public static GenericContainer<?> container() {
        return new GenericContainer<>(DockerImageName.parse("motoserver/moto:5.2.7"))
                .withExposedPorts(5000)
                .waitingFor(Wait.forHttp("/moto-api/").forPort(5000));
    }

    public static URI endpoint(GenericContainer<?> moto) {
        return URI.create("http://" + moto.getHost() + ":" + moto.getMappedPort(5000));
    }

    public static SnsClient sns(GenericContainer<?> moto) {
        return SnsClient.builder().endpointOverride(endpoint(moto)).region(Region.of(REGION))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(KEY, KEY))).build();
    }

    public static SqsClient sqs(GenericContainer<?> moto) {
        return SqsClient.builder().endpointOverride(endpoint(moto)).region(Region.of(REGION))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(KEY, KEY))).build();
    }

    /** A new queue that gets what the topic gets, raw: only the body, as stats and tournament get it on AWS. */
    public static String queueOn(SnsClient sns, SqsClient sqs, String topicArn, String name) {
        String url = sqs.createQueue(r -> r.queueName(name)).queueUrl();
        String arn = sqs.getQueueAttributes(r -> r.queueUrl(url).attributeNames(QueueAttributeName.QUEUE_ARN))
                .attributes().get(QueueAttributeName.QUEUE_ARN);
        sns.subscribe(r -> r.topicArn(topicArn).protocol("sqs").endpoint(arn)
                .attributes(Map.of("RawMessageDelivery", "true")));
        return url;
    }
}
