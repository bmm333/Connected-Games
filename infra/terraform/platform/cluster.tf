resource "aws_cloudwatch_log_group" "ecs" {
  name              = "/ecs/connected-games"
  retention_in_days = 7

}
resource "aws_service_discovery_http_namespace" "main" {
  name = "connected-games"
}
resource "aws_ecs_cluster" "main" {
  name = "connected-games"
  service_connect_defaults {
    namespace = aws_service_discovery_http_namespace.main.arn
  }
}
data "aws_ssm_parameter" "ecs_ami" {
  name = "/aws/service/ecs/optimized-ami/amazon-linux-2023/arm64/recommended/image_id"
}
resource "aws_launch_template" "ecs" {
  name_prefix            = "connected-games-ecs-"
  image_id               = data.aws_ssm_parameter.ecs_ami.insecure_value
  instance_type          = "t4g.small"
  update_default_version = true

  user_data = base64encode("#!/bin/bash\necho ECS_CLUSTER=${aws_ecs_cluster.main.name} >> /etc/ecs/ecs.config\n")

  iam_instance_profile {
    arn = aws_iam_instance_profile.ecs.arn
  }

  metadata_options {
    http_tokens = "required"
  }

  network_interfaces {
    associate_public_ip_address = true
    security_groups             = [aws_security_group.ecs.id]
  }
}

resource "aws_autoscaling_group" "ecs" {
  name                = "connected-games-ecs"
  min_size            = 1
  max_size            = 3
  vpc_zone_identifier = aws_subnet.public[*].id

  launch_template {
    id      = aws_launch_template.ecs.id
    version = aws_launch_template.ecs.latest_version
  }
  tag {
    key                 = "AmazonECSManaged"
    value               = "true"
    propagate_at_launch = true
  }
  tag {
    key                 = "Name"
    value               = "connected-games-ecs"
    propagate_at_launch = true
  }
  lifecycle {
    ignore_changes = [desired_capacity]
  }

  depends_on = [
    aws_iam_role_policy_attachment.ecs_instance,
    aws_vpc_security_group_egress_rule.ecs_out,
    aws_route_table_association.public,
  ]
}

resource "aws_ecs_capacity_provider" "main" {
  name = "connected-games"

  auto_scaling_group_provider {
    auto_scaling_group_arn         = aws_autoscaling_group.ecs.arn
    managed_termination_protection = "DISABLED"

    managed_scaling {
      status          = "ENABLED"
      target_capacity = 100
    }
  }
}

resource "aws_ecs_cluster_capacity_providers" "main" {
  cluster_name       = aws_ecs_cluster.main.name
  capacity_providers = [aws_ecs_capacity_provider.main.name]

  default_capacity_provider_strategy {
    capacity_provider = aws_ecs_capacity_provider.main.name
    weight            = 1
  }
}
