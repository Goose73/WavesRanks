# WavesRanks console smoke test.
# Starts the local Paper 1.21.11 server (with LuckPerms installed), drives
# console commands, captures server stdout/stderr continuously to log files
# (so the stdout pipe never fills up and blocks the server), then stops.
#
# Output: smoke-console.log (with '>>> <command>' section delimiters that
# verify-smoke.ps1 parses) and smoke-stderr.log.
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
            try { _log.Flush(); _log.Dispose(); } catch { }
            try { _err.Flush(); _err.Dispose(); } catch { }
        }
    }
}
"@

$root      = $PSScriptRoot
$serverDir = Join-Path $root 'server'
$java      = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
$logPath   = Join-Path $root 'smoke-console.log'
$errPath   = Join-Path $root 'smoke-stderr.log'

[PaperRunner]::Start($java, '-Xms1G -Xmx2G -jar paper-1.21.11-133.jar --nogui', $serverDir, $logPath, $errPath)
[PaperRunner]::WriteRaw('=== smoke test started ===')

# Wait for the server to reach "Done (x.xxs)!" (max 180 s).
$sw = [System.Diagnostics.Stopwatch]::StartNew()
while (-not [PaperRunner]::Done -and $sw.Elapsed.TotalSeconds -lt 180) {
    Start-Sleep -Milliseconds 250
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

if ([PaperRunner]::Done) {
    [PaperRunner]::WriteRaw('=== server ready, sending commands ===')
    # each entry: @(pause before sending in ms, command, extra waits: quietMs, maxMs)
    $commands = @(
        @(0,    'plugins',                         800,  6000),
        @(0,    'ranks',                           900,  8000),
        @(0,    'ranks set Notch high_a',          900,  8000),
        @(0,    'ranks set Notch higha',           900,  8000),
        @(0,    'ranks set Herobrine low_b',       900,  8000),
        @(0,    'ranks set Steve s',               900,  8000),
        @(0,    'ranks set Alex s',                900,  8000),
        @(0,    'ranks set Bobby s',               900,  8000),
        @(0,    'ranks set Chrissy s',             900,  8000),
        @(0,    'ranks set Chrissy high_f',        900,  8000),
        @(0,    'ranks set Notch low_c',           900,  8000),
        @(0,    'ranks remove Herobrine',          900,  8000),
        @(0,    'ranks chat',                      900,  8000),
        @(0,    'ranks reload',                   1300, 10000),
        @(0,    'ranks set Notch zzz',             900,  8000),
        @(0,    'ranks set Bad-Name s',            900,  8000),
        @(0,    'ranks remove Nobody',             900,  8000),
        @(0,    'ranks chat',                      900,  8000),
        @(0,    'ranks',                           900,  8000),
        @(0,    'lp user Notch parent info',      1500, 12000),
        @(0,    'lp user Steve parent info',      1500, 12000),
        @(0,    'lp user Chrissy parent info',    1500, 12000),
        @(0,    'lp user Herobrine parent info',  1500, 12000),
        @(0,    'lp group tier_low_c info',       1500, 12000),
        @(0,    'lp group tier_s info',           1500, 12000),
        @(0,    'lp user b50ad385-829d-3141-a216-7e7d7539ba7f parent info', 1500, 12000),
        @(0,    'lp user 5627dd98-e6be-3c21-b8a8-e92344183641 parent info', 1500, 12000),
        @(0,    'lp user 2f263e26-34e0-3424-8d00-ab1599a44a33 parent info', 1500, 12000),
        @(2500, 'stop',                           1200, 12000)
    )
    foreach ($c in $commands) {
        if ($c[0] -gt 0) { Start-Sleep -Milliseconds $c[0] }
        [PaperRunner]::WriteRaw(">>> $($c[1])")
        [PaperRunner]::Send($c[1])
        Wait-Quiet -QuietMs $c[2] -MaxMs $c[3]
    }
    if (-not [PaperRunner]::P.WaitForExit(60000)) {
        try { [PaperRunner]::P.Kill() } catch { }
        [PaperRunner]::WriteRaw('=== server did not exit after stop; killed ===')
    }
    # Give the async readers a moment to flush the last lines.
    Start-Sleep -Milliseconds 600
    [PaperRunner]::WriteRaw("=== server exited with code $([PaperRunner]::P.ExitCode) ===")
} else {
    [PaperRunner]::WriteRaw('=== TIMEOUT waiting for Done ===')
    try { [PaperRunner]::P.Kill() } catch { }
}
[PaperRunner]::CloseLogs()
Write-Host "smoke test finished; log at $logPath"
