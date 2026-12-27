resource "aws_ecs_task_definition" "database_init" {
  family                   = "connected-games-database-init"
  network_mode             = "bridge"
  requires_compatibilities = ["EC2"]
  execution_role_arn       = aws_iam_role.execution.arn

  container_definitions = jsonencode([{
    name      = "database-init"
    image     = "postgres:18.6"
    memory    = 128
    essential = true
    command   = ["bash", "-c", file("${path.module}/../../docker/postgres/init/01-service-schemas.sh")]

    environment = [
      { name = "PGHOST", value = aws_db_instance.main.address },
      { name = "POSTGRES_USER", value = aws_db_instance.main.username },
      { name = "POSTGRES_DB", value = aws_db_instance.main.db_name },
    ]

    secrets = concat(
      [{ name = "PGPASSWORD", valueFrom = "${aws_db_instance.main.master_user_secret[0].secret_arn}:password::" }],
      [for name, parameter in aws_ssm_parameter.db_password : { name = "${upper(name)}_DB_PASSWORD", valueFrom = parameter.arn }],
    )

    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.ecs.name
        awslogs-region        = "eu-central-1"
        awslogs-stream-prefix = "database-init"
      }
    }
  }])
}
