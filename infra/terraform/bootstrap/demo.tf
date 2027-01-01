resource "random_password" "demo" {
  length  = 20
  special = false
}

resource "aws_ssm_parameter" "demo_password_hash" {
  name  = "/connected-games/identity/demo-password-hash"
  type  = "SecureString"
  value = random_password.demo.bcrypt_hash
}

output "demo_password" {
  value     = random_password.demo.result
  sensitive = true
}
