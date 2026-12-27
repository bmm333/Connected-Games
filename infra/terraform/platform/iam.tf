data "aws_iam_policy_document" "ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "ecs_instance" {
  name               = "connected-games-ecs-instance"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}
resource "aws_iam_role_policy_attachment" "ecs_instance" {
  for_each = toset([
    "arn:aws:iam::aws:policy/service-role/AmazonEC2ContainerServiceforEC2Role",
    "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore",
  ])

  role       = aws_iam_role.ecs_instance.name
  policy_arn = each.key
}
resource "aws_iam_instance_profile" "ecs" {
  name = "connected-games-ecs-instance"
  role = aws_iam_role.ecs_instance.name
}

data "aws_iam_policy_document" "tasks_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "execution" {
  name               = "connected-games-task-execution"
  assume_role_policy = data.aws_iam_policy_document.tasks_assume.json
}

resource "aws_iam_role_policy_attachment" "execution" {
  role       = aws_iam_role.execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

data "aws_iam_policy_document" "read_secrets" {
  statement {
    actions   = ["ssm:GetParameters"]
    resources = concat([for p in aws_ssm_parameter.db_password : p.arn], [aws_ssm_parameter.jwt_private_key.arn, data.aws_ssm_parameter.demo_password_hash.arn])
  }

  statement {
    actions   = ["secretsmanager:GetSecretValue"]
    resources = [aws_db_instance.main.master_user_secret[0].secret_arn]
  }
}

resource "aws_iam_role_policy" "read_secrets" {
  name   = "read-secrets"
  role   = aws_iam_role.execution.id
  policy = data.aws_iam_policy_document.read_secrets.json
}






data "aws_iam_policy_document" "publish_match_completed" {
  statement {
    actions   = ["sns:Publish"]
    resources = [aws_sns_topic.match_completed.arn]
  }
}

data "aws_iam_policy_document" "consume_match_completed" {
  for_each = local.consumers

  statement {
    actions = [
      "sqs:GetQueueUrl",
      "sqs:GetQueueAttributes",
      "sqs:ReceiveMessage",
      "sqs:DeleteMessage",
      "sqs:ChangeMessageVisibility",
    ]
    resources = [aws_sqs_queue.match_completed[each.key].arn]
  }
}

locals {
  task_policies = merge(
    { match = data.aws_iam_policy_document.publish_match_completed.json },
    { for app in local.consumers : app => data.aws_iam_policy_document.consume_match_completed[app].json },
  )
}

resource "aws_iam_role" "task" {
  for_each = local.task_policies

  name               = "connected-games-${each.key}"
  assume_role_policy = data.aws_iam_policy_document.tasks_assume.json
}

resource "aws_iam_role_policy" "task" {
  for_each = local.task_policies

  name   = "match-completed"
  role   = aws_iam_role.task[each.key].id
  policy = each.value
}
