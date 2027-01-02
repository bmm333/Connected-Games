locals {
  database_url = "jdbc:postgresql://${aws_db_instance.main.address}:5432/connectedgames"
  jwks_uri     = "http://identity:8101/api/identity/.well-known/jwks.json"
  with_demo    = "classpath:db/migration,classpath:db/demo"
  apps = {
    identity = {
      port = 8101
      environment = {
        SPRING_DATASOURCE_URL   = local.database_url
        SPRING_FLYWAY_LOCATIONS = local.with_demo
        CATALOG_URL             = "http://catalog:8102/api/catalog"
      }
      secrets = {
        IDENTITY_DB_PASSWORD        = aws_ssm_parameter.db_password["identity"].arn
        IDENTITY_JWT_PRIVATE_KEY    = aws_ssm_parameter.jwt_private_key.arn
        IDENTITY_DEMO_PASSWORD_HASH = data.aws_ssm_parameter.demo_password_hash.arn
      }
    }
    catalog = {
      port = 8102
      environment = {
        SPRING_DATASOURCE_URL   = local.database_url
        SPRING_FLYWAY_LOCATIONS = local.with_demo
        IDENTITY_JWKS_URI       = local.jwks_uri
        MATCH_URL               = "http://match:8103/api/match"
      }
      secrets = {
        CATALOG_DB_PASSWORD = aws_ssm_parameter.db_password["catalog"].arn
      }
    }
    match = {
      port = 8103
      environment = {
        SPRING_DATASOURCE_URL     = local.database_url
        IDENTITY_JWKS_URI         = local.jwks_uri
        MATCH_COMPLETED_TOPIC_ARN = aws_sns_topic.match_completed.arn
        MQTT_URL                  = "tcp://${aws_network_interface.broker.private_ip}:1883"
      }
      secrets = {
        MATCH_DB_PASSWORD = aws_ssm_parameter.db_password["match"].arn
      }
    }
    tournament = {
      port = 8104
      environment = {
        SPRING_DATASOURCE_URL = local.database_url
        IDENTITY_JWKS_URI     = local.jwks_uri
        CATALOG_URL           = "http://catalog:8102/api/catalog"
        TOURNAMENT_QUEUE      = aws_sqs_queue.match_completed["tournament"].name
      }
      secrets = {
        TOURNAMENT_DB_PASSWORD = aws_ssm_parameter.db_password["tournament"].arn
      }
    }
    stats = {
      port = 8105
      environment = {
        SPRING_DATASOURCE_URL = local.database_url
        IDENTITY_JWKS_URI     = local.jwks_uri
        STATS_QUEUE           = aws_sqs_queue.match_completed["stats"].name
      }
      secrets = {
        STATS_DB_PASSWORD = aws_ssm_parameter.db_password["stats"].arn
      }
    }
    gateway = {
      port = 8100
      environment = {
        IDENTITY_JWKS_URI       = local.jwks_uri
        GATEWAY_IDENTITY_URL    = "http://identity:8101"
        GATEWAY_CATALOG_URL     = "http://catalog:8102"
        GATEWAY_MATCH_URL       = "http://match:8103"
        GATEWAY_TOURNAMENT_URL  = "http://tournament:8104"
        GATEWAY_STATS_URL       = "http://stats:8105"
        GATEWAY_ALLOWED_ORIGINS = "https://${var.domain}"
      }
      secrets = {}
    }
  }
}
data "aws_ssm_parameter" "image_tag" {
  name = "/connected-games/image-tag"
}
data "aws_ecr_repository" "app" {
  for_each = local.apps
  name     = "connected-games/${each.key}"
}
resource "aws_ecs_task_definition" "app" {
  for_each = local.apps

  family                   = "connected-games-${each.key}"
  network_mode             = "bridge"
  requires_compatibilities = ["EC2"]
  execution_role_arn       = aws_iam_role.execution.arn
  task_role_arn            = try(aws_iam_role.task[each.key].arn, null)

  container_definitions = jsonencode([{
    name      = each.key
    image     = "${data.aws_ecr_repository.app[each.key].repository_url}:${data.aws_ssm_parameter.image_tag.insecure_value}"
    cpu       = 256
    memory    = 512
    essential = true
    portMappings = [{
      name          = "http"
      containerPort = each.value.port
      hostPort      = 0
      protocol      = "tcp"
      appProtocol   = "http"
    }]
    environment = [for name, value in merge({ SPRING_PROFILES_ACTIVE = "aws", AWS_REGION = "eu-central-1" }, each.value.environment) : { name = name, value = value }]
    secrets     = [for name, arn in each.value.secrets : { name = name, valueFrom = arn }]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.ecs.name
        awslogs-region        = "eu-central-1"
        awslogs-stream-prefix = each.key
      }
    }
  }])
}
resource "aws_ecs_service" "app" {
  for_each = { for name, app in local.apps : name => app if name != "gateway" }

  name            = each.key
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.app[each.key].arn
  desired_count   = 1

  capacity_provider_strategy {
    capacity_provider = aws_ecs_capacity_provider.main.name
    weight            = 1
  }
  service_connect_configuration {
    enabled   = true
    namespace = aws_service_discovery_http_namespace.main.arn

    service {
      port_name      = "http"
      discovery_name = each.key

      client_alias {
        port     = each.value.port
        dns_name = each.key
      }
    }
  }

  depends_on = [aws_ecs_cluster_capacity_providers.main]
}

resource "aws_ecs_service" "gateway" {
  name            = "gateway"
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.app["gateway"].arn
  desired_count   = 1

  capacity_provider_strategy {
    capacity_provider = aws_ecs_capacity_provider.main.name
    weight            = 1
  }
  service_connect_configuration {
    enabled   = true
    namespace = aws_service_discovery_http_namespace.main.arn
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.gateway.arn
    container_name   = "gateway"
    container_port   = local.apps.gateway.port
  }

  health_check_grace_period_seconds = 120

  depends_on = [aws_ecs_service.app, aws_lb_listener.https]
}
