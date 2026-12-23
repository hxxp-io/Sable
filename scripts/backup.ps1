<#
.SYNOPSIS
    Backs up the Sable project (working tree + full git history + TODO.md) to a local folder.

.DESCRIPTION
    Two layers, both under -Destination:

      1. A MIRROR of the repository (robocopy /MIR), refreshed on every run. It holds the working
         tree including uncommitted work and the .git folder, minus things that can be rebuilt or
         downloaded again: tools/ (~6 GB vendored toolchain), build outputs and Gradle/Kotlin caches.
         Files deleted from the project are deleted from the mirror on the next run.

      2. Daily SNAPSHOTS in _sable-snapshots\ that the mirror never touches: a `git bundle --all`
         (every branch and commit, written consistently by git itself) plus a zip of uncommitted and
         untracked files, taken on the first run of each day (later edits that day are in the mirror
         only). The mirror runs first, so a snapshot problem never stops it updating; a failed or
         interrupted snapshot is redone on the next run. The last 30 days are kept. If something bad reaches the mirror - a
         corrupted file, a bad commit, files deleted by the sync tool - an older snapshot still has
         the good version. Restore history with: git clone <file>.bundle <folder>

    Safety guards, because this repository sits under a file-sync tool that has previously emptied
    the git index and renamed files in place (see the sync-tool memory note). The script refuses to
    mirror when:
      * the destination overlaps the project folder (compared case-insensitively);
      * the destination is a non-empty folder this script did not create (/MIR would delete
        everything else in it) - it must be empty, new, or already hold _sable-backup.log;
      * git cannot resolve HEAD, sees no tracked files, or reports broken object connectivity;
      * more than -MaxMissing tracked files are missing from disk.
    Sync-tool "(# ... #)" conflict copies ARE backed up: when the tool renames a file in place, the
    conflict copy can be the only copy of its content.

    All git calls use --no-optional-locks so a background run never writes .git/index or collides
    with git commands running at the same time. Only one backup runs at a time.

    Exit codes: 0 = backed up (or skipped because another backup was running).
                1 = failed or refused. With -Quiet: 2 instead, so an async Claude Code hook with
                    asyncRewake reports it - except a failure identical to one already reported in
                    the last hour, which exits 0 (still logged) so a persistent failure can't loop.

.PARAMETER Destination
    Backup folder. Default: D:\Projects\Sable App

.PARAMETER MaxMissing
    Largest number of tracked files that may be missing from disk before the mirror is refused.
    Default: 25.

.PARAMETER KeepDays
    Number of daily snapshots to keep. Default: 30.

.PARAMETER Quiet
    Print nothing on success (for running from a hook). Errors still go to stderr, and the failure
    exit code becomes 2.

.EXAMPLE
    pwsh -NoProfile -File scripts/backup.ps1
#>
[CmdletBinding()]
param(
    [string] $Destination = 'D:\Projects\Sable App',
    [ValidateRange(0, 100000)] [int] $MaxMissing = 25,
    [ValidateRange(1, 3650)]   [int] $KeepDays   = 30,
    [switch] $Quiet
)

$ErrorActionPreference = 'Stop'
$Source      = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path.TrimEnd('\')
$LogName     = '_sable-backup.log'
$SnapDirName = '_sable-snapshots'
$IgnoreCase  = [System.StringComparison]::OrdinalIgnoreCase
# Last failure this script reported to the Claude Code hook (inside .git: local, never committed).
$StateFile   = Join-Path $Source '.git\sable-backup-last-failure.txt'

function Write-Info([string] $Message) { if (-not $Quiet) { Write-Host $Message } }

function Write-BackupLog([string] $Message) {
    try {
        if (Test-Path -LiteralPath $Destination) {
            $stamp = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'
            Add-Content -LiteralPath (Join-Path $Destination $LogName) -Value "$stamp  $Message"
        }
    } catch { }   # logging must never mask the real outcome
}

function Stop-Backup([string] $Message, [switch] $NoLog) {
    [Console]::Error.WriteLine("Sable backup: $Message")
    if (-not $NoLog) { Write-BackupLog "FAILED: $Message" }
    $code = 1
    if ($Quiet) {
        # Under the hook, exit 2 wakes Claude to report the failure. A failure that repeats every turn
        # (D: unplugged, a file always locked) must not wake it every turn - that would loop - so the
        # same message is re-reported at most once an hour. It is still logged every time.
        $code = 2
        try {
            if (Test-Path -LiteralPath $StateFile) {
                $prev = Get-Item -LiteralPath $StateFile
                $same = (Get-Content -LiteralPath $StateFile -Raw).Trim() -eq $Message.Trim()
                if ($same -and ((Get-Date) - $prev.LastWriteTime).TotalHours -lt 1) { $code = 0 }
            }
            if ($code -eq 2) { Set-Content -LiteralPath $StateFile -Value $Message }
        } catch { }
    }
    exit $code
}

function Invoke-Git {
    # --no-optional-locks: never refresh/write .git/index from a background run.
    # stderr is dropped: a failing fsck can print thousands of lines, which the hook would relay.
    $out = & git --no-optional-locks -c core.quotepath=off -C $Source @args 2>$null
    if ($LASTEXITCODE -ne 0) { Stop-Backup "NOT made - 'git $($args -join ' ')' failed (exit $LASTEXITCODE)." }
    return , @($out)
}

function Test-PathInside([string] $Child, [string] $Parent) {
    $Child.Equals($Parent, $IgnoreCase) -or $Child.StartsWith("$Parent\", $IgnoreCase)
}

# One backup at a time (two Claude sessions finishing together, or a manual run during a hook run).
$mutex = New-Object System.Threading.Mutex($false, 'Local\SableProjectBackup')
$haveMutex = $false
$oldEncoding = [Console]::OutputEncoding
try {
    # Read git's output as UTF-8 (with core.quotepath=off below) so non-ASCII filenames survive.
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    try { $haveMutex = $mutex.WaitOne(0) }
    catch [System.Threading.AbandonedMutexException] { $haveMutex = $true }  # previous holder died; we own it now
    if (-not $haveMutex) {
        Write-Info 'Another Sable backup is already running; skipping.'
        exit 0
    }

    # ── Guards ────────────────────────────────────────────────────────────────────────────────
    if (-not (Get-Command git -ErrorAction SilentlyContinue)) { Stop-Backup 'NOT made - git is not on PATH.' }
    if (-not (Test-Path -LiteralPath (Join-Path $Source '.git'))) { Stop-Backup "NOT made - no .git folder in $Source." }

    if (-not [System.IO.Path]::IsPathFullyQualified($Destination)) {
        Stop-Backup -NoLog "NOT made - -Destination must be a full path such as D:\Backups\Sable (got '$Destination')."
    }
    $destRoot = [System.IO.Path]::GetPathRoot($Destination)
    if (-not $destRoot -or -not (Test-Path -LiteralPath $destRoot)) {
        Stop-Backup -NoLog "NOT made - drive $destRoot is not available."
    }

    $sourceFull = [System.IO.Path]::GetFullPath($Source).TrimEnd('\')
    $destFull   = [System.IO.Path]::GetFullPath($Destination).TrimEnd('\')
    if ((Test-PathInside $destFull $sourceFull) -or (Test-PathInside $sourceFull $destFull)) {
        Stop-Backup -NoLog 'NOT made - the destination overlaps the project folder.'
    }

    # /MIR deletes everything in the destination that is not in the project, so only ever mirror into
    # a folder this script owns: new, empty, or already marked by our log file.
    if (Test-Path -LiteralPath $destFull) {
        $owned = Test-Path -LiteralPath (Join-Path $destFull $LogName)
        $empty = -not (Get-ChildItem -LiteralPath $destFull -Force | Select-Object -First 1)
        if (-not ($owned -or $empty)) {
            Stop-Backup -NoLog ("NOT made - $destFull is not empty and is not a Sable backup folder " +
                "(no $LogName). Mirroring would delete its contents. Use an empty folder.")
        }
    } else {
        New-Item -ItemType Directory -Path $destFull | Out-Null
    }
    if (-not (Test-Path -LiteralPath (Join-Path $destFull $LogName))) {
        Set-Content -LiteralPath (Join-Path $destFull $LogName) -Value "# Sable backup log. This folder is managed by scripts/backup.ps1 - files here that are not in the project get deleted."
    }

    $head = (Invoke-Git rev-parse --verify --short 'HEAD^{commit}')[0]
    $tracked = Invoke-Git ls-files
    if ($tracked.Count -eq 0) {
        Stop-Backup ('NOT made - git sees no tracked files. The index has probably been emptied by the sync ' +
                     'tool; fix it with "git reset --mixed HEAD" (never --hard), then run the backup again.')
    }
    $missing = Invoke-Git ls-files --deleted
    if ($missing.Count -gt $MaxMissing) {
        Stop-Backup ("NOT made - $($missing.Count) tracked files are missing from disk (limit $MaxMissing). " +
                     'Mirroring now would delete them from the backup too. Check "git status" first.')
    }
    $null = Invoke-Git fsck --connectivity-only --no-progress   # refuse to copy a broken .git over a good one

    # ── Mirror ────────────────────────────────────────────────────────────────────────────────
    # Runs BEFORE the snapshot, so a snapshot problem can never stop the mirror from updating.
    $excludeDirs = @(
        (Join-Path $Source 'tools'),        # vendored Android SDK + Gradle (~6 GB, re-downloadable)
        (Join-Path $Source 'build'),
        (Join-Path $Source 'app\build'),
        (Join-Path $Source '.gradle'),
        (Join-Path $Source '.kotlin'),
        $SnapDirName                        # protects the snapshots from the /MIR purge
    )
    $excludeFiles = @($LogName)            # protects the log from the /MIR purge

    $robocopyArgs = @($Source, $destFull, '/MIR', '/R:1', '/W:1', '/MT:8',
                      '/NFL', '/NDL', '/NJH', '/NP', '/XJ',
                      '/XD') + $excludeDirs + @('/XF') + $excludeFiles
    if ($Quiet) { $robocopyArgs += '/NJS' }

    $output = & robocopy @robocopyArgs
    $code = $LASTEXITCODE
    # robocopy: 0-7 = success (bit flags for copied/extra/mismatched), 8+ = some files failed.
    $mirrorOk = $code -lt 8
    if (-not $mirrorOk) { [Console]::Error.WriteLine(($output | Out-String)) }
    elseif (-not $Quiet) { $output | Where-Object { $_.Trim() } | ForEach-Object { Write-Host $_ } }

    # ── Daily snapshot (never touched by the mirror) ──────────────────────────────────────────
    # One per day, taken on the first run of the day: later edits that day are in the mirror only.
    $snapError = $null
    try {
        $snapDir = Join-Path $destFull $SnapDirName
        if (-not (Test-Path -LiteralPath $snapDir)) { New-Item -ItemType Directory -Path $snapDir | Out-Null }
        $today  = Get-Date -Format 'yyyy-MM-dd'
        $bundle = Join-Path $snapDir "sable-$today.bundle"
        if (-not (Test-Path -LiteralPath $bundle)) {
            # Leftovers from an interrupted run (git leaves <file>.lock behind if it is killed).
            Get-ChildItem -LiteralPath $snapDir -Filter '*.tmp*' | Remove-Item -Recurse -Force

            # 1. Uncommitted work: changed vs HEAD (staged or not) + untracked, not-ignored files.
            $changed  = @(& git --no-optional-locks -c core.quotepath=off -C $Source diff --name-only HEAD 2>$null)
            if ($LASTEXITCODE -ne 0) { throw "git diff failed (exit $LASTEXITCODE)" }
            $changed += @(& git --no-optional-locks -c core.quotepath=off -C $Source ls-files -o --exclude-standard 2>$null)
            if ($LASTEXITCODE -ne 0) { throw "git ls-files failed (exit $LASTEXITCODE)" }
            $changed  = @($changed | Where-Object { $_ } | Sort-Object -Unique)
            $zipPath  = Join-Path $snapDir "sable-$today-uncommitted.zip"
            if ($changed.Count -gt 0) {
                Add-Type -AssemblyName System.IO.Compression.FileSystem
                $zipTmp = "$zipPath.tmp"
                $zip = [System.IO.Compression.ZipFile]::Open($zipTmp, 'Create')
                try {
                    foreach ($rel in $changed) {
                        $full = Join-Path $Source $rel
                        if (Test-Path -LiteralPath $full -PathType Leaf) {   # deleted files have nothing to save
                            try { [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $full, $rel) }
                            catch { Write-BackupLog "snapshot skipped locked/unreadable file: $rel" }
                        }
                    }
                } finally { $zip.Dispose() }
                Move-Item -LiteralPath $zipTmp -Destination $zipPath -Force
            }

            # 2. Full history. Written LAST: the bundle's presence marks today's snapshot complete,
            #    so an interrupted run is simply redone on the next one.
            $bundleTmp = "$bundle.tmp"
            $null = & git --no-optional-locks -C $Source bundle create $bundleTmp --all 2>&1
            if ($LASTEXITCODE -ne 0) { throw "git bundle failed (exit $LASTEXITCODE)" }
            Move-Item -LiteralPath $bundleTmp -Destination $bundle -Force

            # 3. Retention: keep the newest $KeepDays days.
            $days = Get-ChildItem -LiteralPath $snapDir -Filter 'sable-*.bundle' | Sort-Object Name -Descending
            foreach ($old in ($days | Select-Object -Skip $KeepDays)) {
                $oldZip = Join-Path $snapDir "$($old.BaseName)-uncommitted.zip"
                Remove-Item -LiteralPath $old.FullName -Force
                if (Test-Path -LiteralPath $oldZip) { Remove-Item -LiteralPath $oldZip -Force }
            }
            Write-BackupLog "snapshot sable-$today written (HEAD $head)"
        }
    } catch {
        $snapError = "$($_.Exception.GetType().Name): $($_.Exception.Message)"
    }

    # ── Outcome ───────────────────────────────────────────────────────────────────────────────
    if (-not $mirrorOk) {
        Stop-Backup ("PARTIALLY made - robocopy exit $code (some files could not be copied, e.g. locked); " +
                     'the rest of the mirror was updated.' + $(if ($snapError) { " Snapshot also failed: $snapError" } else { '' }))
    }
    if ($snapError) { Stop-Backup "mirror updated, but the daily snapshot FAILED: $snapError" }

    $dirty = (Invoke-Git status --porcelain).Count
    $line  = 'OK  HEAD {0}  {1} uncommitted change(s)  robocopy {2}' -f $head, $dirty, $code
    Write-BackupLog $line
    if (Test-Path -LiteralPath $StateFile) { Remove-Item -LiteralPath $StateFile -Force -ErrorAction SilentlyContinue }
    Write-Info "Sable backed up to $destFull ($line)"
    exit 0
}
catch {
    # Anything unexpected still gets logged and reported with the hook's failure code.
    Stop-Backup "FAILED unexpectedly - $($_.Exception.Message)"
}
finally {
    try { [Console]::OutputEncoding = $oldEncoding } catch { }   # leave a manual run's console as we found it
    if ($haveMutex) { $mutex.ReleaseMutex() }
    $mutex.Dispose()
}
