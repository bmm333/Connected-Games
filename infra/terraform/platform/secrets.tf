locals {
  databases = toset(["identity", "catalog", "match", "tournament", "stats"])
}
resource "random_password" "db" {
  for_each = local.databases
  length   = 32
  special  = false
}
resource "aws_ssm_parameter" "db_password" {
  for_each = local.databases

  name  = "/connected-games/${each.key}/db-password"
  type  = "SecureString"
  value = random_password.db[each.key].result
}
resource "tls_private_key" "jwt" {
  algorithm = "RSA"
  rsa_bits  = 2048
}
resource "aws_ssm_parameter" "jwt_private_key" {
  name  = "/connected-games/identity/jwt-private-key"
  type  = "SecureString"
  value = replace(tls_private_key.jwt.private_key_pem_pkcs8, "/-----[A-Z ]+-----|\\n/", "")
}

data "aws_ssm_parameter" "demo_password_hash" {
  name = "/connected-games/identity/demo-password-hash"
}
