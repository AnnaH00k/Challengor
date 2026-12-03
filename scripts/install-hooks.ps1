# Uses the repository's hooks in .githooks/ (the pre-commit hook regenerates documentation/generated).
# Run once per clone: powershell -ExecutionPolicy Bypass -File scripts/install-hooks.ps1
# Git for Windows runs the POSIX hook with its own sh, so nothing else is needed.
$ErrorActionPreference = 'Stop'
$root = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0) { throw 'Not inside a git repository.' }
Set-Location $root
git config core.hooksPath .githooks
if ($LASTEXITCODE -ne 0) { throw 'git config failed.' }
Write-Output 'Git hooks installed: core.hooksPath = .githooks'
