data "aws_sns_topic" "alarms" {
  name = "connected-games-alarms"
}

resource "aws_cloudwatch_log_metric_filter" "errors" {
  name           = "connected-games-errors"
  log_group_name = aws_cloudwatch_log_group.ecs.name
  pattern        = "\" ERROR \""

  metric_transformation {
    name      = "ErrorLines"
    namespace = "ConnectedGames"
    value     = "1"
  }
}

locals {
  alarms = merge(
    {
      load-balancer-5xx = {
        namespace  = "AWS/ApplicationELB"
        metric     = "HTTPCode_ELB_5XX_Count"
        dimensions = { LoadBalancer = aws_lb.main.arn_suffix }
        statistic  = "Sum"
        period     = 300
        periods    = 1
        threshold  = 1
      }
      gateway-5xx = {
        namespace  = "AWS/ApplicationELB"
        metric     = "HTTPCode_Target_5XX_Count"
        dimensions = { LoadBalancer = aws_lb.main.arn_suffix, TargetGroup = aws_lb_target_group.gateway.arn_suffix }
        statistic  = "Sum"
        period     = 300
        periods    = 1
        threshold  = 5
      }
      gateway-unhealthy = {
        namespace  = "AWS/ApplicationELB"
        metric     = "UnHealthyHostCount"
        dimensions = { LoadBalancer = aws_lb.main.arn_suffix, TargetGroup = aws_lb_target_group.gateway.arn_suffix }
        statistic  = "Maximum"
        period     = 60
        periods    = 5
        threshold  = 1
      }
      broker-status-check = {
        namespace  = "AWS/EC2"
        metric     = "StatusCheckFailed"
        dimensions = { InstanceId = aws_instance.broker.id }
        statistic  = "Maximum"
        period     = 60
        periods    = 2
        threshold  = 1
      }
      error-logs = {
        namespace  = aws_cloudwatch_log_metric_filter.errors.metric_transformation[0].namespace
        metric     = aws_cloudwatch_log_metric_filter.errors.metric_transformation[0].name
        dimensions = {}
        statistic  = "Sum"
        period     = 300
        periods    = 1
        threshold  = 10
      }
    },
    {
      for consumer in local.consumers : "${consumer}-dead-letter" => {
        namespace  = "AWS/SQS"
        metric     = "ApproximateNumberOfMessagesVisible"
        dimensions = { QueueName = aws_sqs_queue.dead_letter[consumer].name }
        statistic  = "Maximum"
        period     = 300
        periods    = 1
        threshold  = 1
      }
    },
  )
}

resource "aws_cloudwatch_metric_alarm" "platform" {
  for_each = local.alarms

  alarm_name          = "connected-games-${each.key}"
  namespace           = each.value.namespace
  metric_name         = each.value.metric
  dimensions          = each.value.dimensions
  statistic           = each.value.statistic
  period              = each.value.period
  evaluation_periods  = each.value.periods
  comparison_operator = "GreaterThanOrEqualToThreshold"
  threshold           = each.value.threshold
  treat_missing_data  = "notBreaching"
  alarm_actions       = [data.aws_sns_topic.alarms.arn]
}

resource "aws_cloudwatch_event_rule" "task_stopped" {
  name = "connected-games-task-stopped"

  event_pattern = jsonencode({
    source        = ["aws.ecs"]
    "detail-type" = ["ECS Task State Change"]
    detail = {
      clusterArn = [aws_ecs_cluster.main.arn]
      lastStatus = ["STOPPED"]
      "$or" = [
        { stopCode = ["TaskFailedToStart"] },
        { stopCode = ["EssentialContainerExited"], containers = { exitCode = [{ "anything-but" = 0 }] } },
        { stoppedReason = [{ prefix = "Task failed" }] },
      ]
    }
  })
}

resource "aws_cloudwatch_event_target" "task_stopped" {
  rule = aws_cloudwatch_event_rule.task_stopped.name
  arn  = data.aws_sns_topic.alarms.arn
}
