variable "subscription_id" {
  description = "Azure subscription (student credit)"
  type        = string
}

variable "resource_group" {
  type    = string
  default = "ARQSOFT-ODSOFT_GROUP"
}

variable "location" {
  type    = string
  default = "austriaeast"
}

variable "vm_name" {
  type    = string
  default = "ARQSOFT-ODSOFT"
}

variable "vm_size" {
  description = "16 GB is needed for staging and prod together (about 6 GB each, see jenkins/p2/AZURE-VM.md)"
  type        = string
  default     = "Standard_B4as_v2"
}

variable "admin_user" {
  type    = string
  default = "azureuser"
}

variable "ssh_public_key_file" {
  type    = string
  default = "~/.ssh/ARQSOFT-ODSOFT_key.pub"
}

variable "allowed_cidrs" {
  description = "Addresses that can reach SSH, Jenkins and the applications, for example [\"1.2.3.4/32\"]. Keep the real list out of Git (terraform.tfvars is ignored)."
  type        = list(string)
}

variable "repo_url" {
  type    = string
  default = "https://github.com/Max1124/Part2_ARQSOFT_ODSOFT_G6.git"
}

output "ssh" {
  value = "ssh ${var.admin_user}@${azurerm_public_ip.ip.fqdn}"
}

output "public_ip" {
  value = azurerm_public_ip.ip.ip_address
}
