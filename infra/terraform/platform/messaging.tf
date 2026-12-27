locals {
  consumers = toset(["stats", "tournament"])
}
resource "aws_sns_topic" "match_completed" {
  name = "match-completed"
}
resource "aws_sqs_queue" "dead_letter" {
  for_each                  = local.consumers
  name                      = "${each.key}-match-completed-dlq"
  message_retention_seconds = 1209600
}
resource "aws_sqs_queue" "match_completed" {
  for_each = local.consumers

  name                       = "${each.key}-match-completed"
  visibility_timeout_seconds = 30
  message_retention_seconds  = 1209600

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.dead_letter[each.key].arn
    maxReceiveCount     = 5
  })
}

data "aws_iam_policy_document" "sns_to_queue" {
  for_each = local.consumers

  statement {
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.match_completed[each.key].arn]

    principals {
      type        = "Service"
      identifiers = ["sns.amazonaws.com"]
    }

    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [aws_sns_topic.match_completed.arn]
    }
  }
}
resource "aws_sqs_queue_policy" "match_completed" {
  for_each = local.consumers

  queue_url = aws_sqs_queue.match_completed[each.key].id
  policy    = data.aws_iam_policy_document.sns_to_queue[each.key].json
}

resource "aws_sns_topic_subscription" "match_completed" {
  for_each = local.consumers

  topic_arn            = aws_sns_topic.match_completed.arn
  protocol             = "sqs"
  endpoint             = aws_sqs_queue.match_completed[each.key].arn
  raw_message_delivery = true
}
