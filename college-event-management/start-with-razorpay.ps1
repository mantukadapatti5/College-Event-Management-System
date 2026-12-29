param(
    [string]$KeyId
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($KeyId)) {
    $KeyId = Read-Host "Enter your Razorpay live key ID (rzp_live_...)"
}

if (-not $KeyId.StartsWith("rzp_live_", [System.StringComparison]::Ordinal)) {
    throw "Expected a live Razorpay key ID beginning with rzp_live_."
}

$secureSecret = Read-Host "Enter your Razorpay live key secret" -AsSecureString
$secretPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureSecret)
try {
    $KeySecret = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($secretPtr)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($secretPtr)
}

if ([string]::IsNullOrWhiteSpace($KeySecret)) {
    throw "Razorpay key secret cannot be empty."
}

$env:RAZORPAY_KEY_ID = $KeyId
$env:RAZORPAY_KEY_SECRET = $KeySecret

try {
    Write-Host "Starting the application with Razorpay Live Mode."
    mvn spring-boot:run
} finally {
    Remove-Item Env:RAZORPAY_KEY_ID -ErrorAction SilentlyContinue
    Remove-Item Env:RAZORPAY_KEY_SECRET -ErrorAction SilentlyContinue
    $KeySecret = $null
}
