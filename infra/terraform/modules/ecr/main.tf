variable "repository_names" {
  type = list(string)
}

variable "retain_image_count" {
  type    = number
  default = 5
}

resource "aws_ecr_repository" "repos" {
  for_each             = toset(var.repository_names)
  name                 = each.value
  image_tag_mutability = "MUTABLE"
  force_delete         = true

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_lifecycle_policy" "repos" {
  for_each   = aws_ecr_repository.repos
  repository = each.value.name
  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Keep only the most recent N images to minimize storage cost"
        selection = {
          tagStatus   = "any"
          countType   = "imageCountMoreThan"
          countNumber = var.retain_image_count
        }
        action = {
          type = "expire"
        }
      }
    ]
  })
}

output "repository_arns" {
  value = [for r in aws_ecr_repository.repos : r.arn]
}

output "repository_urls" {
  value = { for k, r in aws_ecr_repository.repos : k => r.repository_url }
}
