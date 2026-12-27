resource "aws_ssm_parameter" "broker" {
  for_each = toset(["ca.crt", "broker.crt", "broker.key"])

  name  = "/connected-games/broker/${each.key}"
  type  = "SecureString"
  value = file("${path.module}/../../cloud/pki/pki-out/${each.key}")
}
