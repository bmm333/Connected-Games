locals {
  github_repository = "bmm333/Connected-Games"
  account_id        = data.aws_caller_identity.current.account_id
  task_roles        = ["connected-games-task-execution", "connected-games-match", "connected-games-stats", "connected-games-tournament"]
}

data "aws_caller_identity" "current" {}

resource "aws_ssm_parameter" "image_tag" {
  name  = "/connected-games/image-tag"
  type  = "String"
  value = "5c19f7f"

  lifecycle {
    ignore_changes = [value]
  }
}

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

data "aws_iam_policy_document" "github_assume" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = ["repo:${local.github_repository}:environment:aws"]
    }
  }
}

resource "aws_iam_role" "deploy" {
  name               = "connected-games-deploy"
  assume_role_policy = data.aws_iam_policy_document.github_assume.json
}

data "aws_iam_policy_document" "deploy" {
  statement {
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages",
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart",
    ]
    resources = [for repository in aws_ecr_repository.service : repository.arn]
  }

  statement {
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.player.arn]
  }

  statement {
    actions   = ["s3:PutObject", "s3:DeleteObject"]
    resources = ["${aws_s3_bucket.player.arn}/*"]
  }

  statement {
    actions   = ["ssm:PutParameter"]
    resources = [aws_ssm_parameter.image_tag.arn]
  }

  statement {
    actions = ["ecs:DescribeClusters", "ecs:DescribeServices", "ecs:UpdateService"]
    resources = [
      "arn:aws:ecs:eu-central-1:${local.account_id}:cluster/connected-games",
      "arn:aws:ecs:eu-central-1:${local.account_id}:service/connected-games/*",
    ]
  }

  statement {
    actions   = ["ecs:DescribeTaskDefinition", "ecs:RegisterTaskDefinition"]
    resources = ["*"]
  }

  statement {
    actions   = ["iam:PassRole"]
    resources = [for role in local.task_roles : "arn:aws:iam::${local.account_id}:role/${role}"]

    condition {
      test     = "StringEquals"
      variable = "iam:PassedToService"
      values   = ["ecs-tasks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role_policy" "deploy" {
  name   = "deploy"
  role   = aws_iam_role.deploy.id
  policy = data.aws_iam_policy_document.deploy.json
}

output "deploy_role" {
  value     = aws_iam_role.deploy.arn
  sensitive = true
}
