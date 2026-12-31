# WavesRanks v1.1.1 console smoke test (two scenarios).
# Starts the local Paper 1.21.11 server (with LuckPerms and WavesRanks 1.1.1),
# drives console commands through stdin, captures stdout/stderr continuously
# (so the stdout pipe never fills up and blocks the server), then stops.
#
# Scenario A (fresh install): smoke-console.log + smoke-stderr.log
#   Wipes WavesRanks/LuckPerms plugin data, runs 12-tier + staff tag checks,
#   then copies tierlist.yml/config.yml and LuckPerms' priority and users
#   exports to smoke-tierlist-a.yml / smoke-config-a.yml /
#   smoke-priorities.json.gz / smoke-users.json.gz at the repo root before
#   scenario B wipes the plugin folders.
# Scenario B (v1.0.0 upgrade): smoke-legacy-console.log + smoke-legacy-stderr.log
#   Wipes again, seeds a v1.0.0 13-tier tierlist.yml and an old config.yml,
#   then checks backup creation, migration warnings, grey legacy rows and
#   manual reassignment out of High E / Low E.
#
# Run: powershell -ExecutionPolicy Bypass -File smoke.ps1
# Then: powershell -ExecutionPolicy Bypass -File verify-smoke.ps1
$ErrorActionPreference = 'Continue'

Add-Type -TypeDefinition @"
using System;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Threading;

public static class PaperRunner {
    public static Process P;
    static StreamWriter _log;
    static StreamWriter _err;
    static long _lastWrite;
    public static volatile bool Done;
    private static readonly object Gate = new object();

    public static long LastWriteTicks { get { return Interlocked.Read(ref _lastWrite); } }

    public static void Start(string exe, string args, string workDir, string logPath, string errPath) {
        CloseLogs();
        Done = false;
        Interlocked.Exchange(ref _lastWrite, DateTime.UtcNow.Ticks);
        _log = new StreamWriter(new FileStream(logPath, FileMode.Create, FileAccess.Write, FileShare.ReadWrite), new UTF8Encoding(false));
        _log.AutoFlush = true;
        _err = new StreamWriter(new FileStream(errPath, FileMode.Create, FileAccess.Write, FileShare.ReadWrite), new UTF8Encoding(false));
        _err.AutoFlush = true;
        P = new Process();
        P.StartInfo = new ProcessStartInfo(exe, args) {
            WorkingDirectory = workDir,
            UseShellExecute = false,
            RedirectStandardInput = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true
        };
        P.OutputDataReceived += (s, e) => {
            if (e.Data == null) return;
            lock (Gate) { _log.WriteLine(e.Data); Interlocked.Exchange(ref _lastWrite, DateTime.UtcNow.Ticks); }
            if (e.Data.Contains("Done (")) Done = true;
        };
        P.ErrorDataReceived += (s, e) => {
            if (e.Data == null) return;
            lock (Gate) { _err.WriteLine(e.Data); Interlocked.Exchange(ref _lastWrite, DateTime.UtcNow.Ticks); }
        };
        P.Start();
        P.BeginOutputReadLine();
        P.BeginErrorReadLine();
    }

    public static void Send(string line) { P.StandardInput.WriteLine(line); P.StandardInput.Flush(); }
    public static void WriteRaw(string line) { lock (Gate) { _log.WriteLine(line); } }
    public static void WriteErr(string line) { lock (Gate) { _err.WriteLine(line); } }
    public static void CloseLogs() {
        lock (Gate) {
            try { if (_log != null) { _log.Flush(); _log.Dispose(); } } catch { }
            try { if (_err != null) { _err.Flush(); _err.Dispose(); } } catch { }
            _log = null;
            _err = null;
        }
    }
}
"@

$root      = $PSScriptRoot
$serverDir = Join-Path $root 'server'
$pluginsDir = Join-Path $serverDir 'plugins'
$wrDir     = Join-Path $pluginsDir 'WavesRanks'
$lpDir     = Join-Path $pluginsDir 'LuckPerms'
$java      = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
$jarName   = 'WavesRanks-1.1.1.jar'
$jarPath   = Join-Path $pluginsDir $jarName

function Reset-PluginData {
    # Fresh, deterministic state for each scenario.
    foreach ($dir in @($wrDir, $lpDir)) {
        if (Test-Path -LiteralPath $dir) {
            Remove-Item -LiteralPath $dir -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    Start-Sleep -Milliseconds 300
}

function Ensure-Jar {
    if (-not (Test-Path -LiteralPath $jarPath -PathType Leaf)) {
        Write-Host "ERROR: expected $jarPath not found. Build the v1.1.1 jar first." -ForegroundColor Red
        exit 1
    }
    Get-ChildItem -LiteralPath $pluginsDir -Filter 'WavesRanks-*.jar' -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -ine $jarName } |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force -ErrorAction SilentlyContinue }
}

# Waits until the log has been quiet for $QuietMs (after at least $MinMs), or $MaxMs elapsed.
function Wait-Quiet {
    param([int]$QuietMs = 800, [int]$MinMs = 500, [int]$MaxMs = 9000)
    $w = [System.Diagnostics.Stopwatch]::StartNew()
    while ($w.ElapsedMilliseconds -lt $MaxMs) {
        $age = ([DateTime]::UtcNow.Ticks - [PaperRunner]::LastWriteTicks) / 10000.0
        if ($w.ElapsedMilliseconds -ge $MinMs -and $age -ge $QuietMs) { break }
        Start-Sleep -Milliseconds 100
    }
}

# Runs one server lifecycle with the given command sequence.
function Invoke-Scenario {
    param(
        [string]$Label,
        [string]$LogPath,
        [string]$ErrPath,
        [object[]]$Commands
    )
    Write-Host "=== Starting scenario $Label ==="
    [PaperRunner]::Start($java, '-Xms1G -Xmx2G -jar paper-1.21.11-133.jar --nogui', $serverDir, $LogPath, $ErrPath)
    [PaperRunner]::WriteRaw("=== smoke test started ($Label) ===")

    # Wait for the server to reach "Done (x.xxs)!" (max 180 s).
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    while (-not [PaperRunner]::Done -and $sw.Elapsed.TotalSeconds -lt 180) {
        Start-Sleep -Milliseconds 250
    }

    if ([PaperRunner]::Done) {
        [PaperRunner]::WriteRaw('=== server ready, sending commands ===')
        foreach ($c in $Commands) {
            if ($c[0] -gt 0) { Start-Sleep -Milliseconds $c[0] }
            [PaperRunner]::WriteRaw(">>> $($c[1])")
            [PaperRunner]::Send($c[1])
            Wait-Quiet -QuietMs $c[2] -MaxMs $c[3]
            if ($c[1] -like 'lp export *' -and $c.Length -gt 4 -and $c[4] -is [string]) {
                # LP export writes asynchronously; wait for the .json.gz file.
                $expFile = Join-Path $lpDir $c[4]
                $ew = [System.Diagnostics.Stopwatch]::StartNew()
                while ($ew.Elapsed.TotalSeconds -lt 15) {
                    if (Test-Path -LiteralPath $expFile -PathType Leaf) { break }
                    Start-Sleep -Milliseconds 250
                }
                if (-not (Test-Path -LiteralPath $expFile -PathType Leaf)) {
                    [PaperRunner]::WriteRaw("=== LP export file missing: $expFile ===")
                }
            }
        }
        if (-not [PaperRunner]::P.WaitForExit(60000)) {
            try { [PaperRunner]::P.Kill() } catch { }
            [PaperRunner]::WriteRaw('=== server did not exit after stop; killed ===')
        }
        Start-Sleep -Milliseconds 600
        [PaperRunner]::WriteRaw("=== server exited with code $([PaperRunner]::P.ExitCode) ===")
    } else {
        [PaperRunner]::WriteRaw('=== TIMEOUT waiting for Done ===')
        try { [PaperRunner]::P.Kill() } catch { }
    }
    [PaperRunner]::CloseLogs()
    Write-Host "Scenario $Label finished; log at $LogPath"
}

# ---------------------------------------------------------------------------
# Scenario A - fresh install, 12 tiers + staff tags + LuckPerms priorities
# ---------------------------------------------------------------------------
Reset-PluginData
Ensure-Jar

$logA   = Join-Path $root 'smoke-console.log'
$errA   = Join-Path $root 'smoke-stderr.log'
$expA   = 'smoke-priorities.json.gz'
$expUsers = 'smoke-users.json.gz'
$uuidDream = 'e6135a83-d680-39d6-b4be-65a3d8bb97ad'

$commandsA = @(
    @(0,    'plugins',                                     800,  6000),
    @(0,    'ranks',                                       900,  8000),
    @(0,    'ranks chat',                                  900,  8000),
    @(0,    'ranks set Notch high_a',                      900,  8000),
    @(0,    'ranks set Notch higha',                       900,  8000),
    @(0,    'ranks set Herobrine low_b',                   900,  8000),
    @(0,    'ranks set Steve s',                           900,  8000),
    @(0,    'ranks set Alex s',                            900,  8000),
    @(0,    'ranks set Bobby s',                           900,  8000),
    @(0,    'ranks set Chrissy s',                         900,  8000),
    @(0,    'ranks set Chrissy high_f',                    900,  8000),
    @(0,    'ranks set Notch low_c',                       900,  8000),
    @(0,    'ranks set Dream sub_f',                       900,  8000),
    @(0,    'ranks set Notch low_e',                       900,  8000),
    @(0,    'ranks set Notch high_e',                      900,  8000),
    @(0,    'ranks remove Herobrine',                      900,  8000),
    @(0,    'ranks chat',                                  900,  8000),
    @(0,    'ranks reload',                               1300, 10000),
    @(0,    'ranks set Notch zzz',                         900,  8000),
    @(0,    'ranks set Bad-Name s',                        900,  8000),
    @(0,    'ranks remove Nobody',                         900,  8000),
    @(0,    'ranks tag set Steve owner',                   900,  8000),
    @(0,    'ranks tag set Steve owner',                   900,  8000),
    @(0,    'ranks tag set Notch admin',                   900,  8000),
    @(0,    'ranks tag set Alex staff',                    900,  8000),
    @(0,    'ranks tag set Chrissy tier_tester',           900,  8000),
    @(0,    'ranks tag set Dream staff',                   900,  8000),
    @(0,    'ranks tag list Steve',                        900,  8000),
    @(0,    'ranks tag list Nobody',                       900,  8000),
    @(0,    'ranks tag remove Alex staff',                 900,  8000),
    @(0,    'ranks tag remove Alex staff',                 900,  8000),
    @(0,    'ranks tag set Steve nope',                    900,  8000),
    @(0,    'lp user 5627dd98-e6be-3c21-b8a8-e92344183641 parent info', 1500, 12000),
    @(0,    'lp user b50ad385-829d-3141-a216-7e7d7539ba7f parent info', 1500, 12000),
    @(0,    'lp user 2f263e26-34e0-3424-8d00-ab1599a44a33 parent info', 1500, 12000),
    @(0,    'lp user 36532b5e-c442-3dbb-a24c-c7e55d0f979a parent info', 1500, 12000),
    @(0,    "lp user $uuidDream parent info",              1500, 12000),
    @(0,    'lp export smoke-priorities --without-users',  2000, 15000, $expA),
    @(0,    'ranks remove Dream',                          900,  8000),
    @(0,    "lp user $uuidDream parent info",              1500, 12000),
    @(0,    'ranks tag remove Dream staff',                900,  8000),
    @(0,    "lp user $uuidDream parent info",              1500, 12000),
    @(0,    'ranks tag list Dream',                        900,  8000),
    @(0,    'ranks set Dream sub_f',                       900,  8000),
    @(0,    'lp group tier_sub_f info',                    1500, 12000),
    @(0,    'lp group tier_s info',                        1500, 12000),
    @(0,    'lp group owner info',                         1500, 12000),
    @(0,    'lp group tier_tester info',                   1500, 12000),
    @(0,    'ranks chat',                                  900,  8000),
    @(0,    'lp export smoke-users',                       2000, 15000, $expUsers),
    @(2500, 'stop',                                       1200, 12000)
)

Invoke-Scenario -Label 'A (fresh install)' -LogPath $logA -ErrPath $errA -Commands $commandsA

# Preserve scenario A's final files and the LuckPerms priority and users
# exports before scenario B wipes both plugin folders.
foreach ($pair in @(
    @((Join-Path $wrDir 'tierlist.yml'),        (Join-Path $root 'smoke-tierlist-a.yml')),
    @((Join-Path $wrDir 'config.yml'),          (Join-Path $root 'smoke-config-a.yml')),
    @((Join-Path $lpDir $expA),                 (Join-Path $root $expA)),
    @((Join-Path $lpDir $expUsers),             (Join-Path $root $expUsers))
)) {
    if (Test-Path -LiteralPath $pair[0] -PathType Leaf) {
        Copy-Item -LiteralPath $pair[0] -Destination $pair[1] -Force
    }
}

# ---------------------------------------------------------------------------
# Scenario B - upgrade from a v1.0.0 13-tier tierlist.yml + old config.yml
# ---------------------------------------------------------------------------
Reset-PluginData
Ensure-Jar
New-Item -ItemType Directory -Path $wrDir -Force | Out-Null

$legacyTierlist = @'
tiers:
  S:
    - Steve
    - Alex
    - Bobby
  High A: []
  Low A: []
  High B: []
  Low B: []
  High C: []
  Low C: []
  High D: []
  Low D: []
  High E:
    - Grian
  Low E:
    - MumboJumbo
  High F:
    - Chrissy
  Low F:
    - Notch
'@
[System.IO.File]::WriteAllText((Join-Path $wrDir 'tierlist.yml'), $legacyTierlist, (New-Object System.Text.UTF8Encoding($false)))

$legacyConfig = @'
# WavesRanks v1.0.0 config (no staff tags, no new tag messages)
s-tier-max: 3
luckperms:
  enabled: true
  mode: prefix
  priority: 1000
  prefix-format: "&#{hex}[{tier}] &r"
  suffix-format: " &r&#{hex}[{tier}]"
gui:
  title: '<dark_gray>Waves SMP <gray>- <white>Tierlist'
messages:
  prefix: '<dark_gray>[<gold>WavesRanks</gold>]<gray> '
  list-header: '<gradient:#9d7bff:#58c96a><bold>Waves SMP Tierlist</bold></gradient>'
  list-footer: ''
  no-players: '<gray>-'
  set-success: '<gray>Added <white>{player}</white> to {tier}<gray>.'
  set-moved: '<gray>Moved <white>{player}</white> from {old_tier}<gray> to {tier}<gray>.'
  set-s-tier-full: '<red>S tier is full ({max} players). <gray>Remove someone first or raise s-tier-max.'
  removed: '<gray>Removed <white>{player}</white> from {tier}<gray>.'
  not-on-list: '<yellow>{player} <gray>is not on the tierlist.'
  unknown-tier: '<red>Unknown tier: <yellow>{input}</yellow><red>. Valid tiers: <gray>{tiers}'
  invalid-player: '<red>Invalid player name: <yellow>{input}</yellow><red>. Use 1-16 letters, numbers or underscores.'
  reloaded: '<gray>Reloaded config and tierlist.'
  player-only: '<red>This can only be used by a player.'
  no-permission: '<red>You do not have permission to do that.'
'@
[System.IO.File]::WriteAllText((Join-Path $wrDir 'config.yml'), $legacyConfig, (New-Object System.Text.UTF8Encoding($false)))

$logB = Join-Path $root 'smoke-legacy-console.log'
$errB = Join-Path $root 'smoke-legacy-stderr.log'

$commandsB = @(
    @(0,    'ranks chat',                  900,  8000),
    @(0,    'ranks set Grian high_f',      900,  8000),
    @(0,    'ranks chat',                  900,  8000),
    @(0,    'ranks set MumboJumbo sub_f',  900,  8000),
    @(0,    'ranks chat',                  900,  8000),
    @(0,    'ranks reload',               1300, 10000),
    @(2500, 'stop',                       1200, 12000)
)

Invoke-Scenario -Label 'B (v1.0.0 upgrade)' -LogPath $logB -ErrPath $errB -Commands $commandsB

Write-Host ''
Write-Host "smoke test finished; logs:"
Write-Host "  $logA"
Write-Host "  $logB"
