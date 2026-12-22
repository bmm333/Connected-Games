package com.connectedgames.match.adapters.out.sns;
import com.connectedgames.match.adapters.out.json.MatchCompletedJson;
import com.connectedgames.match.application.port.out.MatchCompleted;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import software.amazon.awssdk.services.sns.SnsClient;

/**
 *  Used to tell stats and tournament that a match is closed. On AWS: One SNS topic, one SQS queue per service behind it (stats and tournament)
 *  Same json as on mqtt (ADR016)
 * */
public class SnsMatchCompletedPublisher implements MatchCompletedPublisher{
    private final SnsClient sns;
    private final String topicArn;

    public SnsMatchCompletedPublisher(SnsClient sns,String topicArn)
    {
        this.sns=sns;
        this.topicArn=topicArn;
    }
    @Override
    public void publish(MatchCompleted m){
        //client waits for the answer when publish returns sns has the msg, stored more than 1 place.
        //Any error is thrown, so the msg stays in the outbox and is sent again later.
        sns.publish(request -> request.topicArn(topicArn).message(MatchCompletedJson.write(m)));
    }
}
