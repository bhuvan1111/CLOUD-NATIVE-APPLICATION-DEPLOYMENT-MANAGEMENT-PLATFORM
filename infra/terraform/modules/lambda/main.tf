variable "name_prefix" {
  type = string
}

variable "lambda_role_arn" {
  type = string
}

variable "s3_bucket_name" {
  type = string
}

variable "ecr_repositories" {
  type = list(string)
}

variable "ecs_cluster_arn" {
  type = string
}

data "archive_file" "artifact_cleanup" {
  type        = "zip"
  source_dir  = "${path.module}/../../../lambda/artifact_cleanup"
  output_path = "${path.module}/.build/artifact_cleanup.zip"
}

data "archive_file" "deployment_events" {
  type        = "zip"
  source_dir  = "${path.module}/../../../lambda/deployment_events"
  output_path = "${path.module}/.build/deployment_events.zip"
}

resource "aws_lambda_function" "artifact_cleanup" {
  function_name    = "${var.name_prefix}-artifact-cleanup"
  role             = var.lambda_role_arn
  handler          = "handler.lambda_handler"
  runtime          = "python3.12"
  filename         = data.archive_file.artifact_cleanup.output_path
  source_code_hash = data.archive_file.artifact_cleanup.output_base64sha256
  timeout          = 60
  memory_size      = 128

  environment {
    variables = {
      S3_BUCKET_NAME          = var.s3_bucket_name
      ARTIFACT_RETENTION_DAYS = "30"
      ECR_REPOSITORIES        = join(",", var.ecr_repositories)
    }
  }
}

resource "aws_cloudwatch_event_rule" "daily_cleanup" {
  name                = "${var.name_prefix}-daily-cleanup"
  schedule_expression = "rate(1 day)"
}

resource "aws_cloudwatch_event_target" "daily_cleanup" {
  rule = aws_cloudwatch_event_rule.daily_cleanup.name
  arn  = aws_lambda_function.artifact_cleanup.arn
}

resource "aws_lambda_permission" "allow_eventbridge_cleanup" {
  statement_id  = "AllowExecutionFromEventBridgeCleanup"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.artifact_cleanup.function_name
  principal     = "events.amazonaws.com"
  source_arn    = aws_cloudwatch_event_rule.daily_cleanup.arn
}

resource "aws_lambda_function" "deployment_events" {
  function_name    = "${var.name_prefix}-deployment-events"
  role             = var.lambda_role_arn
  handler          = "handler.lambda_handler"
  runtime          = "python3.12"
  filename         = data.archive_file.deployment_events.output_path
  source_code_hash = data.archive_file.deployment_events.output_base64sha256
  timeout          = 30
  memory_size      = 128
}

resource "aws_cloudwatch_event_rule" "ecs_task_state_change" {
  name = "${var.name_prefix}-ecs-task-state"
  event_pattern = jsonencode({
    source      = ["aws.ecs"]
    detail-type = ["ECS Task State Change"]
    detail = {
      clusterArn = [var.ecs_cluster_arn]
      lastStatus = ["STOPPED"]
    }
  })
}

resource "aws_cloudwatch_event_target" "ecs_task_state_change" {
  rule = aws_cloudwatch_event_rule.ecs_task_state_change.name
  arn  = aws_lambda_function.deployment_events.arn
}

resource "aws_lambda_permission" "allow_eventbridge_ecs" {
  statement_id  = "AllowExecutionFromEventBridgeEcs"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.deployment_events.function_name
  principal     = "events.amazonaws.com"
  source_arn    = aws_cloudwatch_event_rule.ecs_task_state_change.arn
}

output "cleanup_lambda_arn" {
  value = aws_lambda_function.artifact_cleanup.arn
}

output "deployment_events_lambda_arn" {
  value = aws_lambda_function.deployment_events.arn
}
