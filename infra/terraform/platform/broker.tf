data "aws_caller_identity" "current" {}

data "aws_ssm_parameter" "broker_ami" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-arm64"
}

data "aws_iam_policy_document" "read_broker_certificates" {
  statement {
    actions   = ["ssm:GetParameter"]
    resources = ["arn:aws:ssm:eu-central-1:${data.aws_caller_identity.current.account_id}:parameter/connected-games/broker/*"]
  }
}

resource "aws_iam_role" "broker" {
  name               = "connected-games-broker"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

resource "aws_iam_role_policy_attachment" "broker" {
  role       = aws_iam_role.broker.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_role_policy" "broker" {
  name   = "read-certificates"
  role   = aws_iam_role.broker.id
  policy = data.aws_iam_policy_document.read_broker_certificates.json
}

resource "aws_iam_instance_profile" "broker" {
  name = "connected-games-broker"
  role = aws_iam_role.broker.name
}

resource "aws_network_interface" "broker" {
  subnet_id       = aws_subnet.public[0].id
  security_groups = [aws_security_group.broker.id]
  tags            = { Name = "connected-games-broker" }
}

resource "aws_eip" "broker" {
  domain            = "vpc"
  network_interface = aws_network_interface.broker.id
  tags              = { Name = "connected-games-broker" }

  depends_on = [aws_internet_gateway.main]
}

resource "aws_instance" "broker" {
  ami                         = data.aws_ssm_parameter.broker_ami.insecure_value
  instance_type               = "t4g.micro"
  iam_instance_profile        = aws_iam_instance_profile.broker.name
  user_data_replace_on_change = true
  user_data = templatefile("${path.module}/broker.sh", {
    mosquitto_conf = file("${path.module}/../../cloud/mosquitto/mosquitto.conf")
    hubs_acl       = file("${path.module}/../../cloud/mosquitto/hubs.acl")
  })

  primary_network_interface {
    network_interface_id = aws_network_interface.broker.id
  }

  metadata_options {
    http_tokens = "required"
  }

  tags = { Name = "connected-games-broker" }

  lifecycle {
    ignore_changes = [ami]
  }

  depends_on = [
    aws_eip.broker,
    aws_iam_role_policy.broker,
    aws_iam_role_policy_attachment.broker,
    aws_route_table_association.public,
  ]
}

resource "aws_route53_record" "mqtt" {
  zone_id = data.aws_route53_zone.main.zone_id
  name    = "mqtt.${var.domain}"
  type    = "A"
  ttl     = 300
  records = [aws_eip.broker.public_ip]
}
