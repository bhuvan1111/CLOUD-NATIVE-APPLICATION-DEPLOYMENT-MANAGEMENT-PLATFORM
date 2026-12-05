variable "name_prefix" {
  type = string
}

variable "s3_bucket_arn" {
  type = string
}

variable "ecr_repository_arns" {
  type = list(string)
}

variable "github_repo_sub" {
  type    = string
  default = ""
}

data "aws_iam_policy_document" "ecs_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "ecs_execution" {
  name               = "${var.name_prefix}-ecs-execution-role"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

resource "aws_iam_role_policy_attachment" "ecs_execution_managed" {
  role       = aws_iam_role.ecs_execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role" "ecs_task" {
  name               = "${var.name_prefix}-ecs-task-role"
  assume_role_policy = data.aws_iam_policy_document.ecs_assume.json
}

data "aws_iam_policy_document" "ecs_task_least_priv" {
  statement {
    sid = "ArtifactBucketAccess"
    actions = [
      "s3:GetObject",
      "s3:PutObject",
      "s3:ListBucket"
    ]
    resources = [
      var.s3_bucket_arn,
      "${var.s3_bucket_arn}/*"
    ]
  }

  statement {
    sid = "EcrPushPull"
    actions = [
      "ecr:GetAuthorizationToken",
      "ecr:BatchCheckLayerAvailability",
      "ecr:GetDownloadUrlForLayer",
      "ecr:BatchGetImage",
      "ecr:PutImage",
      "ecr:InitiateLayerUpload",
      "ecr:UploadLayerPart",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeRepositories"
    ]
    resources = concat(["*"], var.ecr_repository_arns)
  }

  statement {
    sid = "EcsWorkloadManagement"
    actions = [
      "ecs:DescribeClusters",
      "ecs:DescribeServices",
      "ecs:ListServices",
      "ecs:RegisterTaskDefinition",
      "ecs:CreateService",
      "ecs:UpdateService"
    ]
    resources = ["*"]
  }

  statement {
    sid = "CloudWatchReadWrite"
    actions = [
      "cloudwatch:GetMetricStatistics",
      "logs:FilterLogEvents"
    ]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "ecs_task_policy" {
  name   = "${var.name_prefix}-ecs-task-policy"
  role   = aws_iam_role.ecs_task.id
  policy = data.aws_iam_policy_document.ecs_task_least_priv.json
}

data "aws_iam_policy_document" "lambda_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["lambda.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "lambda_cleanup" {
  name               = "${var.name_prefix}-lambda-cleanup-role"
  assume_role_policy = data.aws_iam_policy_document.lambda_assume.json
}

resource "aws_iam_role_policy_attachment" "lambda_basic" {
  role       = aws_iam_role.lambda_cleanup.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole"
}

data "aws_iam_policy_document" "lambda_cleanup_policy" {
  statement {
    actions = ["s3:ListBucket", "s3:DeleteObject"]
    resources = [
      var.s3_bucket_arn,
      "${var.s3_bucket_arn}/builds/*",
      "${var.s3_bucket_arn}/scans/*"
    ]
  }
  statement {
    actions   = ["ecr:ListImages", "ecr:BatchDeleteImage"]
    resources = var.ecr_repository_arns
  }
}

resource "aws_iam_role_policy" "lambda_cleanup_inline" {
  name   = "${var.name_prefix}-lambda-cleanup-policy"
  role   = aws_iam_role.lambda_cleanup.id
  policy = data.aws_iam_policy_document.lambda_cleanup_policy.json
}

output "ecs_execution_role_arn" {
  value = aws_iam_role.ecs_execution.arn
}

output "ecs_task_role_arn" {
  value = aws_iam_role.ecs_task.arn
}

output "lambda_cleanup_role_arn" {
  value = aws_iam_role.lambda_cleanup.arn
}
