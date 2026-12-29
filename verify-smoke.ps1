<#
.SYNOPSIS
    Verifies the output of smoke.ps1 for the WavesRanks Paper plugin.

.DESCRIPTION
    Parses smoke-console.log (sections delimited by '>>> <command>' lines),
    strips ANSI / legacy / MiniMessage colour codes and console prompt junk,
    checks startup, plugin load, command feedback, chat tierlist listings,
    LuckPerms offline-UUID parents and group tags, and the final tierlist.yml
    file. Prints PASS/FAIL/WARN per check and exits 1 if any hard check fails.
#>
param(
    [string]$LogPath      = (Join-Path $PSScriptRoot 'smoke-console.log'),
    [string]$ConfigPath   = (Join-Path $PSScriptRoot 'server\plugins\WavesRanks\config.yml'),
    [string]$TierlistPath = (Join-Path $PSScriptRoot 'server\plugins\WavesRanks\tierlist.yml'),
    [string]$StderrPath   = ''
)

$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($StderrPath)) {
    $StderrPath = Join-Path (Split-Path -Parent $LogPath) 'smoke-stderr.log'
}

$script:Passed   = 0
$script:Failed   = 0
$script:Warnings = 0

function Add-Pass {
    param([string]$Name, [string]$Detail = '')
    $script:Passed++
    $msg = "PASS  $Name"
    if ($Detail) { $msg += "  -- $Detail" }
    Write-Host $msg -ForegroundColor Green
}

function Add-Fail {
    param([string]$Name, [string]$Detail = '')
    $script:Failed++
    $msg = "FAIL  $Name"
    if ($Detail) { $msg += "  -- $Detail" }
    Write-Host $msg -ForegroundColor Red
}

function Add-Warn {
    param([string]$Name, [string]$Detail = '')
    $script:Warnings++
    $msg = "WARN  $Name"
    if ($Detail) { $msg += "  -- $Detail" }
    Write-Host $msg -ForegroundColor Yellow
}

function Check {
    param([string]$Name, [bool]$Ok, [string]$Detail = '')
    if ($Ok) { Add-Pass $Name $Detail } else { Add-Fail $Name $Detail }
}

# Strip ANSI escapes, raw ANSI sequences, legacy section-sign codes
# (including UTF-8/CP1252 mojibake), '&' colour codes and MiniMessage tags.
$script:SectionSign = [string][char]0x00A7
$script:MojibakeLead = [string][char]0x00C2
function Strip-Colors {
    param([string]$Text)
    if ($null -eq $Text) { return '' }
    $t = $Text
    $t = $t -replace "\x1B\[[0-9;]*m", ''
    $t = $t -replace '\[[0-9;]*m', ''
    $legacyRe = '(?:' + $script:MojibakeLead + '.)?' + $script:MojibakeLead + '?' +
                $script:SectionSign + '[0-9A-Fa-fK-Orx]'
    $t = $t -replace $legacyRe, ''
    $t = $t -replace '&#[0-9A-Fa-f]{6}|&[0-9A-Fa-fK-Or]', ''
    $t = $t -replace '<[^>]+>', ''
    return $t
}

# Paper console input echoes stray prompt junk ('> ', '> ra> > ', '[m> > ')
# before or within lines. Strip that and the '[HH:MM:SS LEVEL]:' prefix.
$script:PromptRe = '^(?:[ \t]*[A-Za-z0-9_-]{0,12}>[ \t]*)*[ \t>]*'
function Clean-LogLine {
    param([string]$Line)
    $t = Strip-Colors $Line
    $t = $t -replace $script:PromptRe, ''
    if ($t -match '^\[\d{1,2}:\d{2}:\d{2}(?:[.,]\d+)?\s+[A-Za-z]+\]:\s*(.*)$') {
        $t = $Matches[1]
    }
    $t = $t -replace $script:PromptRe, ''
    return $t.Trim()
}

# 13 fixed tiers, top to bottom.
$Tiers = @(
    @{ Slug = 's';       Label = 'S' },
    @{ Slug = 'high_a';  Label = 'High A' },
    @{ Slug = 'low_a';   Label = 'Low A' },
    @{ Slug = 'high_b';  Label = 'High B' },
    @{ Slug = 'low_b';   Label = 'Low B' },
    @{ Slug = 'high_c';  Label = 'High C' },
    @{ Slug = 'low_c';   Label = 'Low C' },
    @{ Slug = 'high_d';  Label = 'High D' },
    @{ Slug = 'low_d';   Label = 'Low D' },
    @{ Slug = 'high_e';  Label = 'High E' },
    @{ Slug = 'low_e';   Label = 'Low E' },
    @{ Slug = 'high_f';  Label = 'High F' },
    @{ Slug = 'low_f';   Label = 'Low F' }
)
$AllSlugs = @($Tiers | ForEach-Object { $_.Slug })

function Convert-ToSlug {
    param([string]$Name)
    if ([string]::IsNullOrWhiteSpace($Name)) { return $null }
    $k = ($Name -replace '[^A-Za-z0-9]', '').ToLowerInvariant()
    foreach ($t in $Tiers) {
        if ($k -eq ($t.Slug -replace '[^a-z]', '')) { return $t.Slug }
    }
    # Numeric ordinal fallback (1 = S ... 13 = Low F).
    if ($k -match '^\d{1,2}$') {
        $idx = [int]$k - 1
        if ($idx -ge 0 -and $idx -lt $Tiers.Count) { return $Tiers[$idx].Slug }
    }
    return $null
}

function Get-Sections {
    param([string[]]$Lines)
    $sections = New-Object 'System.Collections.Generic.List[object]'
    $startup  = New-Object 'System.Collections.Generic.List[string]'
    $current  = $null
    foreach ($line in $Lines) {
        if ($line -match '^(?:[ \t]*[A-Za-z0-9_-]{0,12}>[ \t]*)*>>>\s*(.+?)\s*$') {
            $current = [pscustomobject]@{
                Command = $Matches[1].Trim()
                Lines   = (New-Object 'System.Collections.Generic.List[string]')
            }
            $sections.Add($current)
        }
        elseif ($null -eq $current) {
            $startup.Add($line)
        }
        else {
            $current.Lines.Add($line)
        }
    }
    return [pscustomobject]@{
        Startup  = $startup.ToArray()
        Sections = $sections.ToArray()
    }
}

function Get-SectionText {
    param($Section)
    if ($null -eq $Section) { return '' }
    $cleaned = foreach ($l in $Section.Lines) { Clean-LogLine $l }
    return ($cleaned -join "`n")
}

function Find-FirstSection {
    param($Sections, [string]$Command)
    for ($i = 0; $i -lt $Sections.Count; $i++) {
        if ($Sections[$i].Command -ieq $Command) {
            return [pscustomobject]@{ Index = $i; Section = $Sections[$i] }
        }
    }
    return $null
}

function Find-AllSections {
    param($Sections, [string]$Command)
    $found = New-Object 'System.Collections.Generic.List[object]'
    for ($i = 0; $i -lt $Sections.Count; $i++) {
        if ($Sections[$i].Command -ieq $Command) {
            $found.Add([pscustomobject]@{ Index = $i; Section = $Sections[$i] })
        }
    }
    return $found.ToArray()
}

# Count distinct High/Low tier tokens mentioned in a text (display, slug or no-underscore).
function Find-SubTierMentions {
    param([string]$Text)
    $found = New-Object 'System.Collections.Generic.HashSet[string]'
    $pattern = '(?i)(?<![A-Za-z0-9])(high|low)\s*[_\s-]?\s*([a-f])(?![A-Za-z0-9])'
    foreach ($m in [regex]::Matches($Text, $pattern)) {
        $slug = ($m.Groups[1].Value.ToLowerInvariant() + '_' + $m.Groups[2].Value.ToLowerInvariant())
        [void]$found.Add($slug)
    }
    return $found
}

# Convert a configured message into a regex with placeholders replaced by '.+?'.
function Convert-MessageToRegex {
    param([string]$Message)
    $m = Strip-Colors $Message
    $m = $m -replace '\{[^}]+\}|%[A-Za-z0-9_]+%|<[A-Za-z0-9_]+>', '%%PH%%'
    $m = [regex]::Escape($m)
    $m = $m -replace '%%PH%%', '.+?'
    return $m
}

function Get-ConfigMessages {
    param([string]$Path)
    $out = New-Object 'System.Collections.Generic.List[object]'
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $out.ToArray() }
    try {
        $lines = Get-Content -LiteralPath $Path
    } catch {
        return $out.ToArray()
    }
    $inMessages   = $false
    $msgIndent    = 0
    $nestedIndent = -1
    foreach ($raw in $lines) {
        if ($raw -match '^\s*#') { continue }
        if ($raw -match '^(\s*)messages\s*:\s*(.*)$') {
            $inMessages = $true
            $msgIndent  = $Matches[1].Length
            $nestedIndent = -1
            continue
        }
        if (-not $inMessages) { continue }
        if ($raw.Trim() -eq '') { continue }
        $indent = 0
        if ($raw -match '^(\s*)') { $indent = $Matches[1].Length }
        if ($indent -le $msgIndent) { $inMessages = $false; $nestedIndent = -1; continue }
        if ($nestedIndent -ge 0 -and $indent -gt $nestedIndent) { continue }
        $nestedIndent = -1
        if ($raw -match '^\s*([A-Za-z0-9_.-]+)\s*:\s*(.*?)\s*$') {
            $key = $Matches[1]
            $val = $Matches[2] -replace '\s+#.*$', ''
            if ($val.Trim() -eq '') { $nestedIndent = $indent; continue }
            $val = Strip-Colors ($val.Trim().Trim('"', "'"))
            if ($val.Length -ge 3) {
                $out.Add([pscustomobject]@{ Key = $key; Value = $val; Regex = (Convert-MessageToRegex $val) })
            }
        }
    }
    return $out.ToArray()
}

# Parse 'tiers:' map -> canonical slug => list of player names.
# Tolerates SnakeYAML anchors/aliases such as 'Low A: &id001 []' / 'High B: *id001'.
$script:TierlistParseWarnings = New-Object 'System.Collections.Generic.List[string]'
function Parse-Tierlist {
    param([string]$Path)
    $map = @{}
    foreach ($slug in $AllSlugs) { $map[$slug] = @() }
    $anchorValues = @{}   # anchor name -> list of names
    $anchorSlugs  = @{}   # slug -> anchor name (for anchored block lists)
    $lines = Get-Content -LiteralPath $Path
    $inTiers = $false
    $tiersIndent = 0
    $current = $null
    foreach ($raw in $lines) {
        $line = $raw -replace '#.*$', ''
        if ($line.Trim() -eq '') { continue }
        $indent = 0
        if ($line -match '^(\s*)') { $indent = $Matches[1].Length }
        if ($line -match '^\s*tiers\s*:\s*(.*)$') {
            $inTiers = $true
            $tiersIndent = $indent
            $current = $null
            continue
        }
        if (-not $inTiers) { continue }
        if ($indent -le $tiersIndent) { $inTiers = $false; continue }
        if ($line -match '^\s*-\s*["'']?([A-Za-z0-9_]+)["'']?\s*$') {
            if ($null -ne $current) { $map[$current] = @($map[$current] + $Matches[1]) }
            continue
        }
        if ($line -match '^\s*["'']?([^:"'']+?)["'']?\s*:\s*(.*)$') {
            $slug = Convert-ToSlug $Matches[1].Trim()
            if ($null -eq $slug) { $current = $null; continue }
            $current = $slug
            $map[$slug] = @()
            $val = $Matches[2].Trim()
            $anchorName = $null
            if ($val -match '^&([A-Za-z0-9_-]+)\s*(.*)$') {
                $anchorName = $Matches[1]
                $val = $Matches[2].Trim()
            }
            if ($val -match '^\*([A-Za-z0-9_-]+)$') {
                $alias = $Matches[1]
                $resolved = $null
                if ($anchorValues.ContainsKey($alias)) {
                    $resolved = @($anchorValues[$alias])
                } else {
                    foreach ($k in $anchorSlugs.Keys) {
                        if ($anchorSlugs[$k] -eq $alias) { $resolved = @($map[$k]); break }
                    }
                }
                if ($null -eq $resolved) {
                    $script:TierlistParseWarnings.Add("unknown YAML alias *$alias for $slug; treated as empty")
                    $resolved = @()
                }
                $map[$slug] = $resolved
                if ($anchorName) { $anchorValues[$anchorName] = @($resolved) }
                $current = $null
                continue
            }
            if ($anchorName -and $val -eq '') { $anchorSlugs[$slug] = $anchorName }
            if ($val -match '^\[(.*)\]$') {
                $items = @()
                foreach ($item in ($Matches[1] -split ',')) {
                    $n = $item.Trim().Trim('"', "'")
                    if ($n -ne '') { $items = @($items + $n) }
                }
                $map[$slug] = $items
                if ($anchorName) { $anchorValues[$anchorName] = @($items) }
                $current = $null
            }
            elseif ($val -ne '') {
                $n = $val.Trim().Trim('"', "'")
                if ($n -ne '') { $map[$slug] = @($n) }
            }
        }
    }
    return $map
}

# Detect a tier line and return @{ Slug; Rest } or $null.
function Get-TierLine {
    param([string]$CleanLine)
    $t = $CleanLine -replace '^\[WavesRanks\]\s*[:\-]?\s*', ''

    # S tier: starts with S / [S] / S Tier followed by a separator.
    if ($t -cmatch '^\[?S\]?(?:\s+Tier)?\s*(?::|\s*[-|>]|\s+)(.*)$') {
        return @{ Slug = 's'; Rest = $Matches[1] }
    }
    if ($t -match '^s\s*(?::|[-|>])\s*(.*)$') {
        return @{ Slug = 's'; Rest = $Matches[1] }
    }
    # High/Low sub-tiers: display, slug or no-underscore form.
    $m = [regex]::Match($t, '(?i)(?<![A-Za-z0-9])(high|low)\s*[_\s-]?\s*([a-f])(?![A-Za-z0-9])')
    if ($m.Success) {
        $slug = $m.Groups[1].Value.ToLowerInvariant() + '_' + $m.Groups[2].Value.ToLowerInvariant()
        return @{ Slug = $slug; Rest = $t.Substring($m.Index + $m.Length) }
    }
    return $null
}

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
Write-Host "=== WavesRanks smoke log verification ==="
Write-Host "Log:       $LogPath"
Write-Host "Config:    $ConfigPath"
Write-Host "Tierlist:  $TierlistPath"
Write-Host "Stderr:    $StderrPath"
Write-Host ''

if (-not (Test-Path -LiteralPath $LogPath -PathType Leaf)) {
    Add-Fail 'Log file exists' "not found: $LogPath"
    Write-Host "`nSUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings"
    exit 1
}

try {
    $rawLines = @(Get-Content -LiteralPath $LogPath)
} catch {
    Add-Fail 'Log file readable' $_.Exception.Message
    Write-Host "`nSUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings"
    exit 1
}
Add-Pass 'Log file exists and readable' "$($rawLines.Count) lines"

$parsed   = Get-Sections $rawLines
$sections = @($parsed.Sections)
$startupText = (($parsed.Startup | ForEach-Object { Clean-LogLine $_ }) -join "`n")

if (Test-Path -LiteralPath $StderrPath -PathType Leaf) {
    try {
        $stderrLines = @(Get-Content -LiteralPath $StderrPath | Where-Object { $_.Trim() -ne '' })
        if ($stderrLines.Count -gt 0) {
            Add-Warn 'smoke-stderr.log has content' "$($stderrLines.Count) non-empty line(s); first: $($stderrLines[0])"
        }
    } catch {
        Add-Warn 'smoke-stderr.log unreadable' $_.Exception.Message
    }
}

Check 'Server startup reached "Done ("' ($startupText -match 'Done \(') `
    'startup section before first >>> command'
Check 'No "TIMEOUT waiting for Done" marker' (-not ($rawLines -match '=== TIMEOUT waiting for Done ==='))

$exitCodeLine = ($rawLines | Where-Object { $_ -match '^=== server exited with code (-?\d+) ===' } | Select-Object -Last 1)
if ($null -ne $exitCodeLine) {
    $code = [int]([regex]::Match($exitCodeLine, 'code (-?\d+)').Groups[1].Value)
    Check 'Server exited with code 0' ($code -eq 0) "exit code $code"
} else {
    Add-Warn 'Server exit code line' 'no "=== server exited with code N ===" line found (log may be truncated)'
}

# Global error scan.
$badPatterns = @(
    @{ Name = 'Exception';       Re = '(?i)exception' },
    @{ Name = 'Error occurred';  Re = '(?i)error occurred' },
    @{ Name = 'Could not pass event'; Re = '(?i)could not pass event' },
    @{ Name = 'Task # error';    Re = '(?i)Task #\d+' },
    @{ Name = 'Caused by:';      Re = '(?i)^\s*Caused by:' },
    @{ Name = 'Java stack frame'; Re = '^\s+at [\w.$]+\(' }
)
$allClean = @(Strip-Colors ($rawLines -join "`n"))
$badHits = New-Object 'System.Collections.Generic.List[string]'
foreach ($bp in $badPatterns) {
    foreach ($line in ($allClean -split "`n")) {
        if ($line -match $bp.Re) {
            $badHits.Add("$($bp.Name): $($line.Trim())")
            break
        }
    }
}
if ($badHits.Count -eq 0) {
    Add-Pass 'No exceptions / errors / stack traces in log'
} else {
    Add-Fail 'No exceptions / errors / stack traces in log' ($badHits -join ' | ')
}

# Head-skin lookup warnings for fake offline names are expected, but the old
# Paper PlayerProfile cast bug should be flagged if still present.
if ($allClean -match 'Do not cast to com\.destroystokyo\.paper\.profile\.PlayerProfile') {
    Add-Warn 'Head-skin cast bug still present' 'log contains "Do not cast to com.destroystokyo.paper.profile.PlayerProfile"'
}
if ($allClean -match '(?i)Another command is being executed, waiting for it to finish') {
    Add-Warn 'LuckPerms command queueing seen' 'LP commands were queued; UUID/group checks must find output in their sections'
}

Check 'Log contains >>> command sections' ($sections.Count -ge 20) "$($sections.Count) sections"

# /plugins section. Paper 1.21 prints 'Server Plugins (N):' on one line and
# lists the plugin names on following lines; older versions put them together.
$plugins = Find-FirstSection $sections 'plugins'
$pluginsText = Get-SectionText $plugins.Section
$pluginsHeader = (($pluginsText -split "`n") | Where-Object { $_ -match '(?i)(?:Server\s+)?Plugins\s*\(\d+\)' } | Select-Object -First 1)
$pluginsNameLine = (($pluginsText -split "`n") | Where-Object { $_ -match 'WavesRanks' } | Select-Object -First 1)
$wrDisabled = $pluginsText -match '(?i)disabled[^\n]*WavesRanks|WavesRanks[^\n]*disabled'
Check 'WavesRanks enabled in /plugins' ($null -ne $pluginsHeader -and $null -ne $pluginsNameLine -and -not $wrDisabled) `
    "$pluginsHeader | $pluginsNameLine"
if ($pluginsText -match '(?i)LuckPerms') {
    Add-Pass 'LuckPerms installed on test server'
} else {
    Add-Warn 'LuckPerms not shown in /plugins' 'LP checks below may be inconclusive'
}

# Config-derived message patterns (fall back to stable markers if config missing).
$configMessages = @(Get-ConfigMessages $ConfigPath)
if ($configMessages.Count -gt 0) {
    Add-Pass 'Loaded config.yml messages' "$($configMessages.Count) entries"
} else {
    Add-Warn 'config.yml messages unavailable' 'using built-in fallback markers'
}

function Patterns-For {
    param([string]$KeyRegex, [string[]]$Fallback)
    $list = New-Object 'System.Collections.Generic.List[string]'
    foreach ($m in $configMessages) {
        if ($m.Key -match $KeyRegex) { $list.Add($m.Regex) }
    }
    foreach ($f in $Fallback) { $list.Add($f) }
    return $list.ToArray()
}

$patSet      = Patterns-For '(?i)(set|add|move|update|assign|success|changed)' @('(?i)\b(added|moved|set|updated|assigned|placed|now in)\b')
$patFull     = Patterns-For '(?i)(full|max|cap|limit)' @('(?i)\b(full|at capacity|maximum|max|limit)\b')
$patUnknown  = Patterns-For '(?i)(unknown|invalid).*tier|tier.*(unknown|invalid|not found)' @('(?i)(unknown tier|invalid tier|not a valid tier|valid tiers?|available tiers?)')
$patBadName  = Patterns-For '(?i)(invalid|bad|valid).*(player|name)|username' @('(?i)(invalid player|valid player name|invalid name|invalid username|player name)')
$patNotFound = Patterns-For '(?i)(not|never|absent|missing).*(on|in|found|listed|tierlist)|not.on.the.tierlist' @('(?i)(not on the tierlist|not on tierlist|not in the tierlist|not found|not listed)')
$patRemove   = Patterns-For '(?i)(remove|delete|clear)' @('(?i)\b(removed|deleted|cleared)\b')
$patReload   = Patterns-For '(?i)reload' @('(?i)reload(ed)?')
$patError    = @('(?i)(unknown tier|invalid tier|not a valid tier|invalid player|valid player name|not on the tierlist|is not on the tierlist)')

function Match-Any {
    param([string[]]$Patterns, [string]$Text)
    foreach ($p in $Patterns) {
        if ($p -and $Text -match $p) { return $p }
    }
    return $null
}

# Command feedback expectations.
$TrackedPlayers = @('Notch', 'Herobrine', 'Steve', 'Alex', 'Bobby', 'Chrissy')
$ExpectedPlacement = @{
    's'      = @('Steve', 'Alex', 'Bobby')
    'low_c'  = @('Notch')
    'high_f' = @('Chrissy')
}

function Check-SetSuccess {
    param([string]$Cmd, [string]$Player, [string[]]$TierTokens, [string[]]$GoodPatterns)
    $hit = Find-FirstSection $sections $Cmd
    if ($null -eq $hit) { Add-Fail "Feedback: $Cmd" 'command section missing from log'; return }
    $text = Get-SectionText $hit.Section
    $reason = New-Object 'System.Collections.Generic.List[string]'
    if (-not (Match-Any $GoodPatterns $text)) { $reason.Add('no success feedback') }
    if ($text -notmatch "(?i)\b$([regex]::Escape($Player))\b") { $reason.Add("player '$Player' not mentioned") }
    $tierMatched = $false
    foreach ($tt in $TierTokens) { if ($text -match $tt) { $tierMatched = $true; break } }
    if (-not $tierMatched) { $reason.Add("tier ($($TierTokens -join '/')) not mentioned") }
    $err = Match-Any $patError $text
    if ($null -ne $err) { $reason.Add("error text matched: $err") }
    if ($reason.Count -eq 0) {
        Add-Pass "Feedback: $Cmd"
    } else {
        $detail = ($reason -join '; ') + ' | ' + (($text -split "`n" | Select-Object -First 4) -join ' / ')
        Add-Fail "Feedback: $Cmd" $detail
    }
}

Check-SetSuccess 'ranks set Notch high_a'    'Notch'    @('(?i)\bHigh A\b', '(?i)\bhigh_a\b', '(?i)\bhigha\b') $patSet
Check-SetSuccess 'ranks set Notch higha'     'Notch'    @('(?i)\bHigh A\b', '(?i)\bhigh_a\b', '(?i)\bhigha\b') $patSet
Check-SetSuccess 'ranks set Herobrine low_b' 'Herobrine' @('(?i)\bLow B\b', '(?i)\blow_b\b', '(?i)\blowb\b') $patSet
Check-SetSuccess 'ranks set Steve s'         'Steve'    @('(?i)\bS\b', '(?i)\bs-tier\b', '(?i)\bs tier\b') $patSet
Check-SetSuccess 'ranks set Alex s'          'Alex'     @('(?i)\bS\b', '(?i)\bs-tier\b', '(?i)\bs tier\b') $patSet
Check-SetSuccess 'ranks set Bobby s'         'Bobby'    @('(?i)\bS\b', '(?i)\bs-tier\b', '(?i)\bs tier\b') $patSet
Check-SetSuccess 'ranks set Chrissy high_f'  'Chrissy'  @('(?i)\bHigh F\b', '(?i)\bhigh_f\b', '(?i)\bhighf\b') $patSet
Check-SetSuccess 'ranks set Notch low_c'     'Notch'    @('(?i)\bLow C\b', '(?i)\blow_c\b', '(?i)\blowc\b') $patSet

# S-tier full rejection for Chrissy.
$fullHit = Find-FirstSection $sections 'ranks set Chrissy s'
$chrissyHighFHit = Find-FirstSection $sections 'ranks set Chrissy high_f'
if ($null -eq $fullHit) {
    Add-Fail 'Feedback: ranks set Chrissy s (S full)' 'command section missing from log'
} else {
    $text = Get-SectionText $fullHit.Section
    $hasFull = ($null -ne (Match-Any $patFull $text))
    $hasS = ($text -match '(?i)\bS\b')
    $looksSuccess = ($text -match '(?i)(Chrissy\s+(?:was\s+)?(?:added|moved|set|placed)|(?:added|moved|set|placed)[^\n]*Chrissy|Chrissy[^\n]*now in)')
    $ok = $hasFull -and $hasS -and -not $looksSuccess
    $detail = ''
    if (-not $ok) {
        $detail = "full=$( [int]$hasFull ) s=$( [int]$hasS ) successWording=$( [int]$looksSuccess ) | " +
                  (($text -split "`n" | Select-Object -First 4) -join ' / ')
    }
    Check 'Feedback: ranks set Chrissy s (S full)' $ok $detail
}
if ($null -ne $fullHit -and $null -ne $chrissyHighFHit) {
    Check 'S-full rejection happened before Chrissy set to High F' ($fullHit.Index -lt $chrissyHighFHit.Index)
} else {
    Add-Fail 'S-full rejection happened before Chrissy set to High F' 'one or both sections missing'
}

# Remove Herobrine.
$remHit = Find-FirstSection $sections 'ranks remove Herobrine'
if ($null -eq $remHit) {
    Add-Fail 'Feedback: ranks remove Herobrine' 'command section missing from log'
} else {
    $text = Get-SectionText $remHit.Section
    $ok = ($null -ne (Match-Any $patRemove $text)) -and ($text -match '(?i)\bHerobrine\b') -and
          ($null -eq (Match-Any $patNotFound $text))
    Check 'Feedback: ranks remove Herobrine' $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}

# Reload.
$reloadHit = Find-FirstSection $sections 'ranks reload'
if ($null -eq $reloadHit) {
    Add-Fail 'Feedback: ranks reload' 'command section missing from log'
} else {
    $text = Get-SectionText $reloadHit.Section
    Check 'Feedback: ranks reload' ($null -ne (Match-Any $patReload $text)) `
        (($text -split "`n" | Select-Object -First 3) -join ' / ')
}

# Unknown tier error listing valid tiers.
$badTierHit = Find-FirstSection $sections 'ranks set Notch zzz'
if ($null -eq $badTierHit) {
    Add-Fail 'Feedback: ranks set Notch zzz (unknown tier)' 'command section missing from log'
} else {
    $text = Get-SectionText $badTierHit.Section
    $hasUnknown = ($null -ne (Match-Any $patUnknown $text))
    $mentioned = @(Find-SubTierMentions $text)
    Check 'Feedback: ranks set Notch zzz (unknown tier)' ($hasUnknown -and $mentioned.Count -ge 10) `
        "unknownMsg=$hasUnknown, subTiersListed=$($mentioned.Count)/12"
}

# Invalid player name error.
$badNameHit = Find-FirstSection $sections 'ranks set Bad-Name s'
if ($null -eq $badNameHit) {
    Add-Fail 'Feedback: ranks set Bad-Name s (invalid player)' 'command section missing from log'
} else {
    $text = Get-SectionText $badNameHit.Section
    $hasMsg = ($null -ne (Match-Any $patBadName $text))
    $mentionsName = ($text -match 'Bad-Name')
    if (-not $mentionsName -and $hasMsg) {
        Add-Warn 'Feedback: ranks set Bad-Name s' 'error wording present but Bad-Name not echoed'
    }
    Check 'Feedback: ranks set Bad-Name s (invalid player)' $hasMsg `
        (($text -split "`n" | Select-Object -First 3) -join ' / ')
}

# Remove absent player.
$noBodyHit = Find-FirstSection $sections 'ranks remove Nobody'
if ($null -eq $noBodyHit) {
    Add-Fail 'Feedback: ranks remove Nobody (not on tierlist)' 'command section missing from log'
} else {
    $text = Get-SectionText $noBodyHit.Section
    $hasMsg = ($null -ne (Match-Any $patNotFound $text))
    Check 'Feedback: ranks remove Nobody (not on tierlist)' $hasMsg `
        (($text -split "`n" | Select-Object -First 3) -join ' / ')
}

# Chat / no-arg listing sections.
$listingSections = @(Find-AllSections $sections 'ranks') + @(Find-AllSections $sections 'ranks chat')
$listingSections = @($listingSections | Sort-Object -Property Index)
Check 'Listing command sections present' ($listingSections.Count -ge 4) "$($listingSections.Count) sections"

foreach ($entry in $listingSections) {
    $section = $entry.Section
    $cmd = $section.Command
    $tag = "[$($entry.Index)] $cmd"
    $lines = @($section.Lines | ForEach-Object { Clean-LogLine $_ })
    $foundTiers = @{}
    foreach ($line in $lines) {
        $tl = Get-TierLine $line
        if ($null -eq $tl) { continue }
        # Skip lines that mention multiple tiers (headers / valid-tier lists).
        $allMentions = @(Find-SubTierMentions $line)
        if ($allMentions.Count -gt 1 -and $tl.Slug -ne 's') { continue }
        if (-not $foundTiers.ContainsKey($tl.Slug)) { $foundTiers[$tl.Slug] = New-Object 'System.Collections.Generic.List[string]' }
        foreach ($p in $TrackedPlayers) {
            if ($line -match "(?i)\b$([regex]::Escape($p))\b") { $foundTiers[$tl.Slug].Add($p) }
        }
    }
    $missing = @($AllSlugs | Where-Object { -not $foundTiers.ContainsKey($_) })
    Check "Listing $tag : all 13 tier labels" ($missing.Count -eq 0) `
        $(if ($missing.Count) { "missing: $($missing -join ', ')" } else { '' })

    $isInitialEmpty = ($cmd -ieq 'ranks' -and $entry.Index -eq (Find-FirstSection $sections 'ranks').Index)
    $expected = if ($isInitialEmpty) { @{} } else { $ExpectedPlacement }
    $problems = New-Object 'System.Collections.Generic.List[string]'
    $seenPlayers = @{}
    foreach ($slug in $AllSlugs) {
        $actualPlayers = @()
        if ($foundTiers.ContainsKey($slug)) {
            $actualPlayers = @($foundTiers[$slug] | Select-Object -Unique)
        }
        $wantPlayers = @()
        if ($expected.ContainsKey($slug)) { $wantPlayers = @($expected[$slug]) }
        $actualSorted = @($actualPlayers | Sort-Object) -join ','
        $wantSorted   = @($wantPlayers | Sort-Object) -join ','
        if ($actualSorted -cne $wantSorted) {
            $problems.Add("$slug expected [$wantSorted] got [$actualSorted]")
        }
        foreach ($p in $actualPlayers) {
            if ($seenPlayers.ContainsKey($p)) { $problems.Add("$p listed in multiple tiers ($($seenPlayers[$p]), $slug)") }
            else { $seenPlayers[$p] = $slug }
        }
    }
    Check "Listing $tag : exact player placement" ($problems.Count -eq 0) ($problems -join '; ')

    # Empty tiers should show some placeholder (soft check).
    # Only warn when at least 3 tiers are empty and none show a dash/placeholder.
    $emptyTierLines = @()
    foreach ($line in $lines) {
        $tl = Get-TierLine $line
        if ($null -eq $tl) { continue }
        $hasPlayer = $false
        foreach ($p in $TrackedPlayers) { if ($line -match "(?i)\b$([regex]::Escape($p))\b") { $hasPlayer = $true } }
        $rest = $tl.Rest.Trim()
        if (-not $hasPlayer -and $rest -eq '') { $emptyTierLines += $line }
    }
    if ($emptyTierLines.Count -ge 3) {
        $placeholderLines = @($lines | Where-Object { $_ -match '[-*]|\b(none|empty)\b' })
        if ($placeholderLines.Count -eq 0) {
            Add-Warn "Listing $tag : empty-tier placeholder" 'no dash/placeholder seen on empty tier lines'
        }
    }
}

# Final tierlist.yml check.
if (-not (Test-Path -LiteralPath $TierlistPath -PathType Leaf)) {
    Add-Fail 'Final tierlist.yml exists' "not found: $TierlistPath"
} else {
    Add-Pass 'Final tierlist.yml exists'
    try {
        $actualMap = Parse-Tierlist $TierlistPath
        foreach ($pw in $script:TierlistParseWarnings) { Add-Warn 'tierlist.yml YAML' $pw }
        $problems = New-Object 'System.Collections.Generic.List[string]'
        foreach ($slug in $AllSlugs) {
            $want = @()
            if ($ExpectedPlacement.ContainsKey($slug)) { $want = @($ExpectedPlacement[$slug]) }
            $got  = @($actualMap[$slug])
            $wantSort = @($want | Sort-Object) -join ','
            $gotSort  = @($got | Sort-Object) -join ','
            if ($wantSort -cne $gotSort) { $problems.Add("$slug expected [$wantSort] got [$gotSort]") }
        }
        $allNames = @($actualMap.Values | ForEach-Object { $_ })
        if ($allNames -match '(?i)^Herobrine$') { $problems.Add('Herobrine still present in tierlist.yml') }
        Check 'Final tierlist.yml matches expected end state' ($problems.Count -eq 0) ($problems -join '; ')
    } catch {
        Add-Fail 'Final tierlist.yml parseable' $_.Exception.Message
    }
}

# LuckPerms checks. The test server has use-server-uuid-cache: false, so
# name-based 'lp user <name>' lookups go to Mojang and fail for fake names;
# offline UUID sections are authoritative (hard checks). Group info checks are
# hard checks; name-based sections are informational WARN notes only.
$lpMode = 'prefix'
if (Test-Path -LiteralPath $ConfigPath -PathType Leaf) {
    try {
        $cfgRaw = Get-Content -LiteralPath $ConfigPath -Raw
        if ($cfgRaw -match '(?m)^\s*mode:\s*["'']?(prefix|suffix)') { $lpMode = $Matches[1].ToLowerInvariant() }
    } catch { }
}

$UUIDChecks = @(
    @{ Uuid = 'b50ad385-829d-3141-a216-7e7d7539ba7f'; Player = 'Notch';   Expected = 'tier_low_c' },
    @{ Uuid = '5627dd98-e6be-3c21-b8a8-e92344183641'; Player = 'Steve';   Expected = 'tier_s' },
    @{ Uuid = '2f263e26-34e0-3424-8d00-ab1599a44a33'; Player = 'Chrissy'; Expected = 'tier_high_f' }
)
foreach ($u in $UUIDChecks) {
    $cmd = "lp user $($u.Uuid) parent info"
    $hit = Find-FirstSection $sections $cmd
    if ($null -eq $hit) {
        Add-Fail "LP UUID: $($u.Player) parent" "section missing: $cmd"
        continue
    }
    $text = Get-SectionText $hit.Section
    $tierGroups = @([regex]::Matches($text, '\btier_[a-z0-9_]+\b') | ForEach-Object { $_.Value } | Select-Object -Unique)
    $other = @($tierGroups | Where-Object { $_ -ine $u.Expected })
    $ok = ($tierGroups -contains $u.Expected) -and ($other.Count -eq 0)
    $detail = "groups=[$($tierGroups -join ', ')] expected=$($u.Expected)"
    if (-not $ok) { $detail += ' | ' + (($text -split "`n" | Select-Object -First 5) -join ' / ') }
    Check "LP UUID: $($u.Player) parent -> $($u.Expected)" $ok $detail
}

$GroupChecks = @(
    @{ Cmd = 'lp group tier_low_c info'; Group = 'tier_low_c'; Label = '\[Low C\]' },
    @{ Cmd = 'lp group tier_s info';     Group = 'tier_s';     Label = '\[S\]' }
)
foreach ($g in $GroupChecks) {
    $hit = Find-FirstSection $sections $g.Cmd
    if ($null -eq $hit) {
        Add-Fail "LP group: $($g.Group)" "section missing: $($g.Cmd)"
        continue
    }
    $text = Get-SectionText $hit.Section
    $hasGroup = $text -match "(?i)Group Info:\s*$([regex]::Escape($g.Group))"
    $hasTag = $false
    if ($lpMode -eq 'suffix') {
        $hasTag = $text -match "(?i)Suffix:[^\n]*$($g.Label)"
    } else {
        $hasTag = $text -match "(?i)Prefix:[^\n]*$($g.Label)"
    }
    $ok = $hasGroup -and $hasTag
    $detail = "groupInfo=$hasGroup tag($lpMode)=$hasTag"
    if (-not $ok) { $detail += ' | ' + (($text -split "`n" | Select-Object -First 6) -join ' / ') }
    Check "LP group: $($g.Group) has [$($g.Label -replace '\\','')] $lpMode" $ok $detail
}

$NameLPChecks = @(
    @{ Cmd = 'lp user Notch parent info';     Expected = 'tier_low_c' },
    @{ Cmd = 'lp user Steve parent info';     Expected = 'tier_s' },
    @{ Cmd = 'lp user Chrissy parent info';   Expected = 'tier_high_f' },
    @{ Cmd = 'lp user Herobrine parent info'; Expected = '' }
)
foreach ($n in $NameLPChecks) {
    $hit = Find-FirstSection $sections $n.Cmd
    if ($null -eq $hit) {
        Add-Warn "LP name: $($n.Cmd)" 'section missing from log'
        continue
    }
    $text = Get-SectionText $hit.Section
    if ($text -match '(?i)A user for .* could not be found') {
        Add-Warn "LP name: $($n.Cmd)" 'name lookup unresolved (use-server-uuid-cache: false); UUID checks above are authoritative'
        continue
    }
    $tierGroups = @([regex]::Matches($text, '\btier_[a-z0-9_]+\b') | ForEach-Object { $_.Value } | Select-Object -Unique)
    if ($n.Expected -eq '') {
        $ok = ($tierGroups.Count -eq 0)
        Add-Warn "LP name: $($n.Cmd)" $(if ($ok) { 'no tier_* parent (informational)' } else { "unexpected tier_* parent(s): $($tierGroups -join ', ') (informational)" })
    } else {
        $ok = ($tierGroups -contains $n.Expected) -and (@($tierGroups | Where-Object { $_ -ine $n.Expected }).Count -eq 0)
        Add-Warn "LP name: $($n.Cmd)" $(if ($ok) { "resolved by name with $($n.Expected) (informational)" } else { "expected $($n.Expected), found [$($tierGroups -join ', ')] (informational)" })
    }
}

Write-Host ''
Write-Host "SUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings" `
    -ForegroundColor $(if ($script:Failed -gt 0) { 'Red' } else { 'Green' })
if ($script:Failed -gt 0) { exit 1 }
exit 0
