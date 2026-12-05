variable "aws_region" {
  type    = string
  default = "ap-south-1"
}

variable "availability_zones" {
  type    = list(string)
  default = ["ap-south-1a", "ap-south-1b"]
}

variable "s3_bucket_name" {
  type    = string
  default = "cloudops-dev-artifacts-replace-with-unique-suffix"
}

variable "desired_count" {
  type    = number
  default = 0
}

variable "enable_alb" {
  type    = bool
  default = false
}

variable "alert_email" {
  type    = string
  default = ""
}
