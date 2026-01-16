# Build script for Metabase Informix Driver
# This script compiles the Informix driver and generates the JAR file

Write-Host "========================================"
Write-Host "Building Metabase Informix Driver"
Write-Host "========================================"
Write-Host ""

# Get the directory where this script is located
$DRIVER_DIR = Split-Path -Parent $MyInvocation.MyCommand.Path

# Convert to forward slashes for Clojure/EDN compatibility
$DRIVER_DIR_UNIX = $DRIVER_DIR -replace '\\', '/'

# Set the Metabase project directory (parent of informix-driver)
$METABASE_DIR = Join-Path $DRIVER_DIR "..\_metabase"
## SET MATABASE_DIR TO FULL PATH
$METABASE_DIR = (Get-Item $METABASE_DIR).FullName

# Check if Metabase directory exists
if (-not (Test-Path $METABASE_DIR)) {
    #if not, clone the Metabase repository
    Write-Host "Downloading Metabase source code from GitHub..."
    git clone --depth 1 https://github.com/metabase/metabase.git $METABASE_DIR
}

## Verify that the Metabase directory now exists
if (-not (Test-Path $METABASE_DIR)) {
    Write-Host "ERROR: Metabase directory not found at $METABASE_DIR" -ForegroundColor Red
    Write-Host "Please ensure that the Metabase source code is available." -ForegroundColor Red
    exit 1
}

Write-Host "Driver directory: $DRIVER_DIR"
Write-Host "Metabase directory: $METABASE_DIR"
Write-Host ""

# Change to Metabase directory to run the build
Push-Location $METABASE_DIR

try {
    Write-Host "Running Clojure build command..."
    Write-Host ""

    # Build the command arguments
    $sdepsArg = "{:aliases {:informix {:extra-deps {com.metabase/informix-driver {:local/root `"$DRIVER_DIR_UNIX`"}}}}}"
    $buildArg = "{:driver :informix, :project-dir `"$DRIVER_DIR_UNIX`", :target-dir `"$DRIVER_DIR_UNIX`"}"

    # Run the Clojure build command
    & clojure -Sdeps $sdepsArg -X:build:informix build-drivers.build-driver/build-driver! $buildArg

    if ($LASTEXITCODE -ne 0) {
        Write-Host ""
        Write-Host "========================================" -ForegroundColor Red
        Write-Host "BUILD FAILED" -ForegroundColor Red
        Write-Host "========================================" -ForegroundColor Red
        exit 1
    }

    Write-Host ""
    Write-Host "========================================" -ForegroundColor Green
    Write-Host "BUILD SUCCESSFUL" -ForegroundColor Green
    Write-Host "========================================" -ForegroundColor Green
    Write-Host ""

    # Check if the JAR file was created
    $jarFile = Join-Path $DRIVER_DIR "informix.metabase-driver.jar"
    if (Test-Path $jarFile) {
        Write-Host "JAR file created: $jarFile" -ForegroundColor Green

        # Display file size
        $fileSize = (Get-Item $jarFile).Length
        Write-Host "File size: $fileSize bytes"
        Write-Host ""
        Write-Host "To use this driver with Metabase:"
        Write-Host "1. Copy informix.metabase-driver.jar to the Metabase plugins directory"
        Write-Host "2. Restart Metabase"
        Write-Host "3. The Informix driver will be available in the database connection settings"
    } else {
        Write-Host "WARNING: JAR file not found at expected location" -ForegroundColor Yellow
        Write-Host "Expected: $jarFile"
    }

    Write-Host ""
    Write-Host "========================================" -ForegroundColor Green
    Write-Host "Build process completed" -ForegroundColor Green
    Write-Host "========================================" -ForegroundColor Green

} finally {
    # Return to original directory
    Pop-Location
}
