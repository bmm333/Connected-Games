resource "aws_s3_bucket" "player" {
  bucket_prefix = "connected-games-player-"
  force_destroy = true
}

resource "aws_s3_bucket_public_access_block" "player" {
  bucket                  = aws_s3_bucket.player.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_acm_certificate" "player" {
  provider          = aws.us_east_1
  domain_name       = var.domain
  validation_method = "DNS"

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_route53_record" "player_certificate" {
  for_each = { for o in aws_acm_certificate.player.domain_validation_options : o.domain_name => o }

  zone_id         = aws_route53_zone.main.zone_id
  name            = each.value.resource_record_name
  type            = each.value.resource_record_type
  records         = [each.value.resource_record_value]
  ttl             = 60
  allow_overwrite = true
}

resource "aws_acm_certificate_validation" "player" {
  provider                = aws.us_east_1
  certificate_arn         = aws_acm_certificate.player.arn
  validation_record_fqdns = [for r in aws_route53_record.player_certificate : r.fqdn]
}

resource "aws_cloudfront_origin_access_control" "player" {
  name                              = "connected-games-player"
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

data "aws_cloudfront_cache_policy" "optimized" {
  name = "Managed-CachingOptimized"
}

data "aws_cloudfront_response_headers_policy" "security" {
  name = "Managed-SecurityHeadersPolicy"
}

resource "aws_cloudfront_distribution" "player" {
  enabled             = true
  is_ipv6_enabled     = true
  http_version        = "http2and3"
  aliases             = [var.domain]
  default_root_object = "index.html"
  price_class         = "PriceClass_100"

  origin {
    origin_id                = "player"
    domain_name              = aws_s3_bucket.player.bucket_regional_domain_name
    origin_access_control_id = aws_cloudfront_origin_access_control.player.id
  }

  default_cache_behavior {
    target_origin_id           = "player"
    viewer_protocol_policy     = "redirect-to-https"
    allowed_methods            = ["GET", "HEAD"]
    cached_methods             = ["GET", "HEAD"]
    compress                   = true
    cache_policy_id            = data.aws_cloudfront_cache_policy.optimized.id
    response_headers_policy_id = data.aws_cloudfront_response_headers_policy.security.id
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  viewer_certificate {
    acm_certificate_arn      = aws_acm_certificate_validation.player.certificate_arn
    ssl_support_method       = "sni-only"
    minimum_protocol_version = "TLSv1.2_2021"
  }
}

data "aws_iam_policy_document" "player" {
  statement {
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.player.arn}/*"]

    principals {
      type        = "Service"
      identifiers = ["cloudfront.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "AWS:SourceArn"
      values   = [aws_cloudfront_distribution.player.arn]
    }
  }
}

resource "aws_s3_bucket_policy" "player" {
  bucket = aws_s3_bucket.player.id
  policy = data.aws_iam_policy_document.player.json

  depends_on = [aws_s3_bucket_public_access_block.player]
}

resource "aws_route53_record" "player" {
  for_each = toset(["A", "AAAA"])

  zone_id = aws_route53_zone.main.zone_id
  name    = var.domain
  type    = each.key

  alias {
    name                   = aws_cloudfront_distribution.player.domain_name
    zone_id                = aws_cloudfront_distribution.player.hosted_zone_id
    evaluate_target_health = false
  }
}

output "player_bucket" {
  value = aws_s3_bucket.player.bucket
}

output "player_distribution" {
  value = aws_cloudfront_distribution.player.id
}
