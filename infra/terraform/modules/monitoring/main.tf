variable "name_prefix" {
  type = string
}

variable "log_retention_days" {
  type    = number
  default = 7
}

variable "monthly_budget_usd" {
  type    = string
  default = "5.0"
}

variable "alert_email" {
  type    = string
  default = ""
}

resource "aws_cloudwatch_log_group" "platform" {
  name              = "/ecs/${var.name_prefix}"
  retention_in_days = var.log_retention_days
}

resource "aws_budgets_budget" "student_guardrail" {
  count        = var.alert_email != "" ? 1 : 0
  name         = "${var.name_prefix}-monthly-budget"
  budget_type  = "COST"
  limit_amount = var.monthly_budget_usd
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 50
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = [var.alert_email]
  }
}

output "log_group_name" {
  value = aws_cloudwatch_log_group.platform.name
}
