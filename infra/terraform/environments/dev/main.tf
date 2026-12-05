locals {
  name_prefix = "cloudops-dev"
  ecr_repos   = ["cloudops-backend-api", "cloudops-automation-worker", "cloudops-frontend"]
}

module "network" {
  source                 = "../../modules/network"
  name_prefix            = local.name_prefix
  availability_zones     = var.availability_zones
  create_private_subnets = false
}

module "s3" {
  source          = "../../modules/s3"
  bucket_name     = var.s3_bucket_name
  expiration_days = 30
}

module "ecr" {
  source             = "../../modules/ecr"
  repository_names   = local.ecr_repos
  retain_image_count = 5
}

module "iam" {
  source              = "../../modules/iam"
  name_prefix         = local.name_prefix
  s3_bucket_arn       = module.s3.bucket_arn
  ecr_repository_arns = module.ecr.repository_arns
}

module "monitoring" {
  source             = "../../modules/monitoring"
  name_prefix        = local.name_prefix
  log_retention_days = 7
  monthly_budget_usd = "5.0"
  alert_email        = var.alert_email
}

module "ecs" {
  source                 = "../../modules/ecs"
  name_prefix            = local.name_prefix
  aws_region             = var.aws_region
  vpc_id                 = module.network.vpc_id
  subnet_ids             = module.network.public_subnet_ids
  ecs_security_group_id  = module.network.ecs_security_group_id
  ecs_execution_role_arn = module.iam.ecs_execution_role_arn
  ecs_task_role_arn      = module.iam.ecs_task_role_arn
  backend_image          = "${module.ecr.repository_urls["cloudops-backend-api"]}:latest"
  worker_image           = "${module.ecr.repository_urls["cloudops-automation-worker"]}:latest"
  s3_bucket_name         = module.s3.bucket_name
  desired_count          = var.desired_count
  enable_alb             = var.enable_alb
  assign_public_ip       = true
  log_group_name         = module.monitoring.log_group_name
}

module "lambda" {
  source           = "../../modules/lambda"
  name_prefix      = local.name_prefix
  lambda_role_arn  = module.iam.lambda_cleanup_role_arn
  s3_bucket_name   = module.s3.bucket_name
  ecr_repositories = local.ecr_repos
  ecs_cluster_arn  = module.ecs.cluster_arn
}
