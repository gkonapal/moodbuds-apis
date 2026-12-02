param(
    [Parameter(Mandatory = $true)]
    [string]$ProviderEnvironmentFile,

    [string]$OutputFile = (Join-Path $PSScriptRoot '..\artifacts\.env.production')
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $ProviderEnvironmentFile -PathType Leaf)) {
    throw "Provider environment file was not found: $ProviderEnvironmentFile"
}

. $ProviderEnvironmentFile

function Get-RequiredProcessEnvironment([string]$Name) {
    $value = [Environment]::GetEnvironmentVariable($Name, 'Process')
    if ([string]::IsNullOrWhiteSpace($value)) {
        throw "Required provider setting is missing: $Name"
    }
    return $value
}

function Get-OptionalProcessEnvironment([string]$Name, [string]$DefaultValue = '') {
    $value = [Environment]::GetEnvironmentVariable($Name, 'Process')
    if ([string]::IsNullOrWhiteSpace($value)) { return $DefaultValue }
    return $value
}

function New-RandomSecret([int]$ByteCount = 48) {
    $bytes = [byte[]]::new($ByteCount)
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

function ConvertTo-DotEnvValue([string]$Value) {
    if ($null -eq $Value) { return "''" }
    if ($Value.Contains("`r") -or $Value.Contains("`n")) {
        throw 'Environment values must not contain line breaks'
    }
    return "'" + $Value.Replace("'", "\'") + "'"
}

$paymentMode = Get-OptionalProcessEnvironment 'MOODBUDS_RAZORPAY_MODE' 'RAZORPAY'

$settings = [ordered]@{
    MOODBUDS_DB_NAME                         = 'mb'
    MOODBUDS_DB_USERNAME                     = 'moodbuds_app'
    MOODBUDS_DB_PASSWORD                     = New-RandomSecret 36
    MOODBUDS_DB_ROOT_PASSWORD                = New-RandomSecret 48
    MOODBUDS_DB_POOL_MAX_SIZE                = '20'
    MOODBUDS_DB_POOL_MIN_IDLE                = '3'
    MOODBUDS_FLYWAY_ENABLED                  = 'false'
    MOODBUDS_JWT_SECRET                      = New-RandomSecret 64
    MOODBUDS_ALLOWED_ORIGINS                 = 'https://staging.moodbuds.in,https://moodbuds.in,https://www.moodbuds.in'
    MOODBUDS_MEDIA_MAX_FILE_SIZE             = '5MB'
    MOODBUDS_MEDIA_MAX_REQUEST_SIZE          = '50MB'
    MOODBUDS_MEDIA_MAX_IMAGE_BYTES           = '5242880'
    MOODBUDS_MEDIA_MAX_IMAGES_PER_UPLOAD     = '10'
    MOODBUDS_PAYMENT_PROVIDER                = $paymentMode
    MOODBUDS_RAZORPAY_KEY_ID                 = Get-RequiredProcessEnvironment 'MOODBUDS_RAZORPAY_KEY_ID'
    MOODBUDS_RAZORPAY_KEY_SECRET             = Get-RequiredProcessEnvironment 'MOODBUDS_RAZORPAY_KEY_SECRET'
    MOODBUDS_RAZORPAY_WEBHOOK_SECRET         = Get-RequiredProcessEnvironment 'MOODBUDS_RAZORPAY_WEBHOOK_SECRET'
    MOODBUDS_RAZORPAY_BASE_URL               = 'https://api.razorpay.com'
    MOODBUDS_SHIPPING_PROVIDER               = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_PROVIDER' 'SHIPROCKET'
    MOODBUDS_SHIPPING_PRICING                = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_PRICING' 'FREE'
    MOODBUDS_SHIPPING_FLAT_RATE              = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_FLAT_RATE' '0'
    MOODBUDS_SHIPROCKET_BASE_URL             = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPROCKET_BASE_URL' 'https://apiv2.shiprocket.in'
    MOODBUDS_SHIPROCKET_API_EMAIL            = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPROCKET_API_EMAIL'
    MOODBUDS_SHIPROCKET_API_PASSWORD         = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPROCKET_API_PASSWORD'
    MOODBUDS_SHIPROCKET_PICKUP_LOCATION      = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPROCKET_PICKUP_LOCATION'
    MOODBUDS_SHIPROCKET_ORIGIN_PINCODE       = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPROCKET_ORIGIN_PINCODE'
    MOODBUDS_SHIPROCKET_WEBHOOK_TOKEN        = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPROCKET_WEBHOOK_TOKEN'
    MOODBUDS_SHIPROCKET_CHANNEL_ID           = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPROCKET_CHANNEL_ID'
    MOODBUDS_SHIPPING_DEFAULT_WEIGHT_GRAMS   = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_DEFAULT_WEIGHT_GRAMS' '500'
    MOODBUDS_SHIPPING_DEFAULT_LENGTH_CM      = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_DEFAULT_LENGTH_CM' '25'
    MOODBUDS_SHIPPING_DEFAULT_WIDTH_CM       = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_DEFAULT_WIDTH_CM' '20'
    MOODBUDS_SHIPPING_DEFAULT_HEIGHT_CM      = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_DEFAULT_HEIGHT_CM' '5'
    MOODBUDS_SHIPPING_WAREHOUSE_NAME         = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_NAME'
    MOODBUDS_SHIPPING_WAREHOUSE_EMAIL        = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_EMAIL'
    MOODBUDS_SHIPPING_WAREHOUSE_PHONE        = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_PHONE'
    MOODBUDS_SHIPPING_WAREHOUSE_ADDRESS      = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_ADDRESS'
    MOODBUDS_SHIPPING_WAREHOUSE_CITY         = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_CITY'
    MOODBUDS_SHIPPING_WAREHOUSE_STATE        = Get-RequiredProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_STATE'
    MOODBUDS_SHIPPING_WAREHOUSE_COUNTRY      = Get-OptionalProcessEnvironment 'MOODBUDS_SHIPPING_WAREHOUSE_COUNTRY' 'India'
}

$outputDirectory = Split-Path -Parent $OutputFile
New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null

$lines = $settings.GetEnumerator() | ForEach-Object {
    $_.Key + '=' + (ConvertTo-DotEnvValue ([string]$_.Value))
}

Set-Content -LiteralPath $OutputFile -Value $lines -Encoding utf8NoBOM

Write-Output "Created production environment with $($settings.Count) settings at $OutputFile"
Write-Output 'Store this file securely. It contains production database and provider secrets.'
