package com.connectedgames.stats;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

import java.net.URI;
import java.util.Map;

/** SQS in a container (Moto), with fake keys: the tests never reach the real AWS. */
public final class Moto {

    public static final String REGION = "eu-central-1";
    public static final String KEY = "test";
    public static final String QUEUE = "stats-match-completed";
    public static final String DEAD_LETTERS = QUEUE + "-dlq";
    /** Short, as in a test: on AWS Terraform gives 30 seconds and 5 tries. */
    public static final int VISIBILITY_SECONDS = 1;
    public static final int TRIES = 2;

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

    public static SqsClient sqs(GenericContainer<?> moto) {
        return SqsClient.builder().endpointOverride(endpoint(moto)).region(Region.of(REGION))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(KEY, KEY))).build();
    }

    /** The queue of stats with its dead letter queue, as Terraform makes them. Asking twice gives the same queue. */
    public static String queueWithDeadLetters(SqsClient sqs) {
        String deadUrl = sqs.createQueue(r -> r.queueName(DEAD_LETTERS)).queueUrl();
        String deadArn = sqs.getQueueAttributes(r -> r.queueUrl(deadUrl).attributeNames(QueueAttributeName.QUEUE_ARN))
                .attributes().get(QueueAttributeName.QUEUE_ARN);
        sqs.createQueue(r -> r.queueName(QUEUE).attributes(Map.of(
                QueueAttributeName.VISIBILITY_TIMEOUT, String.valueOf(VISIBILITY_SECONDS),
                QueueAttributeName.REDRIVE_POLICY,
                "{\"deadLetterTargetArn\":\"" + deadArn + "\",\"maxReceiveCount\":\"" + TRIES + "\"}")));
        return QUEUE;
    }

    /** Messages still in the queue: waiting or taken by a copy and not deleted yet. */
    public static int left(SqsClient sqs, String queue) {
        String url = sqs.getQueueUrl(r -> r.queueName(queue)).queueUrl();
        Map<QueueAttributeName, String> a = sqs.getQueueAttributes(r -> r.queueUrl(url).attributeNames(
                QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE)).attributes();
        return Integer.parseInt(a.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES))
                + Integer.parseInt(a.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
    }

    public static void send(SqsClient sqs, String queue, String body) {
        String url = sqs.getQueueUrl(r -> r.queueName(queue)).queueUrl();
        sqs.sendMessage(r -> r.queueUrl(url).messageBody(body));
    }
}
