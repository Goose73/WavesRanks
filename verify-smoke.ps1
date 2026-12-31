<#
.SYNOPSIS
    Verifies both console smoke logs of the WavesRanks Paper plugin (v1.1.1).

.DESCRIPTION
    Parses smoke-console.log (Scenario A: fresh install) and
    smoke-legacy-console.log (Scenario B: v1.0.0 upgrade). Sections are
    delimited by '>>> <command>' lines. Strips ANSI / legacy / MiniMessage
    colour codes and console prompt junk, then checks startup, command
    feedback, 12-tier chat listings, staff tags, LuckPerms offline-UUID
    parents, group prefixes/priorities (via the copied lp export at
    smoke-priorities.json.gz) and per-user staff tier suffixes (via the
    copied lp export at smoke-users.json.gz), migration warnings, v1.0.0
    backups and final tierlist.yml files. Prints PASS/FAIL/WARN and
    exits 1 if any hard check fails.
#>
param(
    [string]$LogPath          = (Join-Path $PSScriptRoot 'smoke-console.log'),
    [string]$LegacyLogPath    = (Join-Path $PSScriptRoot 'smoke-legacy-console.log'),
    [string]$ConfigPath       = (Join-Path $PSScriptRoot 'server\plugins\WavesRanks\config.yml'),
    [string]$ConfigPathA      = (Join-Path $PSScriptRoot 'smoke-config-a.yml'),
    [string]$TierlistPath     = (Join-Path $PSScriptRoot 'server\plugins\WavesRanks\tierlist.yml'),
    [string]$TierlistPathA    = (Join-Path $PSScriptRoot 'smoke-tierlist-a.yml'),
    [string]$BackupDir        = (Join-Path $PSScriptRoot 'server\plugins\WavesRanks\backups'),
    [string]$LpDir            = (Join-Path $PSScriptRoot 'server\plugins\LuckPerms'),
    [string]$PriorityExportPath = (Join-Path $PSScriptRoot 'smoke-priorities.json.gz'),
    [string]$UsersExportPath    = (Join-Path $PSScriptRoot 'smoke-users.json.gz'),
    [string]$StderrPath       = '',
    [string]$LegacyStderrPath = ''
)

$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($StderrPath)) {
    $StderrPath = Join-Path (Split-Path -Parent $LogPath) 'smoke-stderr.log'
}
if ([string]::IsNullOrWhiteSpace($LegacyStderrPath)) {
    $LegacyStderrPath = Join-Path (Split-Path -Parent $LegacyLogPath) 'smoke-legacy-stderr.log'
}

$script:Passed   = 0
$script:Failed   = 0
$script:Warnings = 0
$script:Tag      = ''

function Add-Pass {
    param([string]$Name, [string]$Detail = '')
    $script:Passed++
    $msg = "PASS  $($script:Tag)$Name"
    if ($Detail) { $msg += "  -- $Detail" }
    Write-Host $msg -ForegroundColor Green
}

function Add-Fail {
    param([string]$Name, [string]$Detail = '')
    $script:Failed++
    $msg = "FAIL  $($script:Tag)$Name"
    if ($Detail) { $msg += "  -- $Detail" }
    Write-Host $msg -ForegroundColor Red
}

function Add-Warn {
    param([string]$Name, [string]$Detail = '')
    $script:Warnings++
    $msg = "WARN  $($script:Tag)$Name"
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
    # Console messages carry the plugin's "[WavesRanks] " prefix after colour
    # stripping; remove it so line-anchored checks see bare message text.
    $t = $t -replace '^\[WavesRanks\](?:\s*:\s*|\s+)', ''
    return $t.Trim()
}

# 12 v1.1.0 tiers, top to bottom.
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
    @{ Slug = 'high_f';  Label = 'High F' },
    @{ Slug = 'low_f';   Label = 'Low F' },
    @{ Slug = 'sub_f';   Label = 'Sub F' }
)
$AllSlugs = @($Tiers | ForEach-Object { $_.Slug })
$CompetitiveGroups = @($AllSlugs | ForEach-Object { 'tier_' + $_ })
$StaffGroups = @('owner', 'admin', 'staff', 'tier_tester')
$TrackedPlayersA = @('Notch', 'Herobrine', 'Steve', 'Alex', 'Bobby', 'Chrissy', 'Dream')
$TrackedPlayersB = @('Steve', 'Alex', 'Bobby', 'Chrissy', 'Notch', 'Grian', 'MumboJumbo')

function Convert-ToSlug {
    param([string]$Name)
    if ([string]::IsNullOrWhiteSpace($Name)) { return $null }
    $k = ($Name -replace '[^A-Za-z0-9]', '').ToLowerInvariant()
    foreach ($t in $Tiers) {
        if ($k -eq ($t.Slug -replace '[^a-z]', '')) { return $t.Slug }
    }
    # Numeric ordinal fallback (1 = S ... 12 = Sub F).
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

function Find-FirstSection {
    param($Sections, [string]$Command)
    $all = @(Find-AllSections $Sections $Command)
    if ($all.Count -gt 0) { return $all[0] }
    return $null
}

function Find-NthSection {
    param($Sections, [string]$Command, [int]$N)
    $all = @(Find-AllSections $Sections $Command)
    if ($N -ge 0 -and $N -lt $all.Count) { return $all[$N] }
    return $null
}

# Clean lines of a section, excluding echoed console command lines.
function Get-ContentLines {
    param($Section)
    if ($null -eq $Section) { return @() }
    $out = New-Object 'System.Collections.Generic.List[string]'
    foreach ($raw in $Section.Lines) {
        $l = Clean-LogLine $raw
        if ($l -match '^(?:ranks|lp|plugins|stop)(?:\s|$)') { continue }
        $out.Add($l)
    }
    return $out.ToArray()
}

function Get-SectionText {
    param($Section)
    if ($null -eq $Section) { return '' }
    return ((Get-ContentLines $Section) -join "`n")
}

function Get-NthSectionText {
    param($Sections, [string]$Cmd, [int]$N = 0)
    $hit = Find-NthSection $Sections $Cmd $N
    if ($null -eq $hit) { return $null }
    return (Get-SectionText $hit.Section)
}

# Find all tier tokens mentioned in a text (high/low a-f, sub_f/subf, incl. legacy e).
function Find-TierMentions {
    param([string]$Text)
    $found = New-Object 'System.Collections.Generic.HashSet[string]'
    $pattern = '(?i)(?<![A-Za-z0-9])(?:(?:high|low)\s*[_\s-]?\s*[a-f]|sub\s*[_\s-]?\s*f|subf)(?![A-Za-z0-9])'
    foreach ($m in [regex]::Matches($Text, $pattern)) {
        $raw = ($m.Value -replace '[^A-Za-z0-9]', '').ToLowerInvariant()
        if ($raw -like 'sub*') { [void]$found.Add('sub_f') }
        elseif ($raw -match '^(high|low)([a-f])$') {
            [void]$found.Add($Matches[1] + '_' + $Matches[2])
        }
    }
    return $found
}

# Convert a configured message into a case-insensitive regex with placeholders.
function Convert-MessageToRegex {
    param([string]$Message)
    $m = Strip-Colors $Message
    $m = $m -replace '\{[^}]+\}|%[A-Za-z0-9_]+%|<[A-Za-z0-9_]+>', '%%PH%%'
    $m = [regex]::Escape($m)
    $m = $m -replace '%%PH%%', '.+?'
    return '(?im)' + $m
}

function Get-ConfigMessages {
    param([string]$Path)
    $out = New-Object 'System.Collections.Generic.List[object]'
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $out.ToArray() }
    try {
        $lines = Get-Content -Encoding UTF8 -LiteralPath $Path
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

function Patterns-ForKey {
    param($ConfigMessages, [string]$KeyRegex, [string[]]$Fallback)
    $list = New-Object 'System.Collections.Generic.List[string]'
    foreach ($m in $ConfigMessages) {
        if ($m.Key -match $KeyRegex) { $list.Add($m.Regex) }
    }
    foreach ($f in $Fallback) { $list.Add($f) }
    return $list.ToArray()
}

function Match-Any {
    param([string[]]$Patterns, [string]$Text)
    foreach ($p in $Patterns) {
        if ($p -and $Text -match $p) { return $p }
    }
    return $null
}

# Parse 'tiers:' map -> canonical slug => list of player names.
# Tolerates SnakeYAML anchors/aliases such as 'Low A: &id001 []' / 'High B: *id001'.
$script:TierlistParseWarnings = New-Object 'System.Collections.Generic.List[string]'
function Parse-Tierlist {
    param([string]$Path)
    $map = @{}
    foreach ($slug in $AllSlugs) { $map[$slug] = @() }
    $anchorValues = @{}
    $anchorSlugs  = @{}
    $lines = Get-Content -Encoding UTF8 -LiteralPath $Path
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

# Known tier line labels (display, slug, compact) + legacy custom row names.
$script:TierLineLabels = New-Object 'System.Collections.Generic.List[object]'
foreach ($t in $Tiers) {
    [void]$script:TierLineLabels.Add(@{ Label = $t.Label; Slug = $t.Slug })
    [void]$script:TierLineLabels.Add(@{ Label = $t.Slug;  Slug = $t.Slug })
    [void]$script:TierLineLabels.Add(@{ Label = ($t.Slug -replace '_', ''); Slug = $t.Slug })
}
[void]$script:TierLineLabels.Add(@{ Label = 'High E'; Slug = 'high_e' })
[void]$script:TierLineLabels.Add(@{ Label = 'Low E';  Slug = 'low_e' })
# Longest first so 'High A' is tried before shorter prefixes.
$script:TierLineLabels = @($script:TierLineLabels | Sort-Object -Property @{ Expression = { $_.Label.Length }; Descending = $true })

# Detect a tier row line and return @{ Slug; Rest } or $null.
function Get-TierLine {
    param([string]$CleanLine)
    $t = $CleanLine -replace '^\[WavesRanks\]\s*[:\-]?\s*', ''
    $t = $t.Trim()
    $sep = '\xC2?[\xBB:|>\-]'

    if ($t -cmatch '^\[?S\]?(?:\s+Tier)?\s*(?:' + $sep + '|\s+)\s*(.*)$') {
        return @{ Slug = 's'; Rest = $Matches[1].Trim() }
    }
    foreach ($item in $script:TierLineLabels) {
        $re = '^\[?' + [regex]::Escape($item.Label) + '\]?(?:\s+Tier)?\s*(?:' + $sep + '|\s+)\s*(.*)$'
        if ($t -match $re) {
            return @{ Slug = $item.Slug; Rest = $Matches[1].Trim() }
        }
    }
    return $null
}

# Reads a gzipped LuckPerms export file as JSON text (PS 5.1 compatible).
function Read-GzipJson {
    param([string]$Path)
    $fs = [System.IO.File]::OpenRead($Path)
    try {
        $gz = New-Object System.IO.Compression.GZipStream($fs, [System.IO.Compression.CompressionMode]::Decompress)
        try {
            $reader = New-Object System.IO.StreamReader($gz, [System.Text.Encoding]::UTF8)
            try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
        } finally { $gz.Dispose() }
    } finally { $fs.Dispose() }
}

# Active suffix nodes of one user in a LuckPerms export (missing user = none).
function Get-LPUserSuffixNodes {
    param($UsersObj, [string]$Uuid)
    $prop = $UsersObj.PSObject.Properties[$Uuid]
    if ($null -eq $prop -or $null -eq $prop.Value -or $null -eq $prop.Value.nodes) { return @() }
    return @($prop.Value.nodes | Where-Object {
        $_.type -eq 'suffix' -and ($null -eq $_.value -or $_.value -eq $true)
    })
}

# ---------------------------------------------------------------------------
# Shared startup / error scan
# ---------------------------------------------------------------------------
function Check-CommonStartup {
    param([string]$LogPath, [string]$StderrPath, [string[]]$RawLines, $Parsed, [int]$MinSections)
    $startupText = (($Parsed.Startup | ForEach-Object { Clean-LogLine $_ }) -join "`n")
    Check 'Log file exists and readable' ($RawLines.Count -gt 0) "$($RawLines.Count) lines"
    Check 'Server startup reached "Done ("' ($startupText -match 'Done \(') `
        'startup section before first >>> command'
    Check 'No "TIMEOUT waiting for Done" marker' (-not ($RawLines -match '=== TIMEOUT waiting for Done ==='))

    $exitLine = ($RawLines | Where-Object { $_ -match '^=== server exited with code (-?\d+) ===' } | Select-Object -Last 1)
    if ($null -ne $exitLine) {
        $code = [int]([regex]::Match($exitLine, 'code (-?\d+)').Groups[1].Value)
        Check 'Server exited with code 0' ($code -eq 0) "exit code $code"
    } else {
        Add-Warn 'Server exit code line' 'no "=== server exited with code N ===" line found (log may be truncated)'
    }

    $badPatterns = @(
        @{ Name = 'Exception';          Re = '(?i)exception' },
        @{ Name = 'Error occurred';     Re = '(?i)error occurred' },
        @{ Name = 'Could not pass event'; Re = '(?i)could not pass event' },
        @{ Name = 'Task # error';       Re = '(?i)Task #\d+' },
        @{ Name = 'Caused by:';         Re = '(?i)^\s*Caused by:' },
        @{ Name = 'Java stack frame';   Re = '^\s+at [\w.$]+\(' }
    )
    $allClean = @(Strip-Colors ($RawLines -join "`n"))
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

    if (Test-Path -LiteralPath $StderrPath -PathType Leaf) {
        try {
            $stderrLines = @(Get-Content -Encoding UTF8 -LiteralPath $StderrPath | Where-Object { $_.Trim() -ne '' })
            if ($stderrLines.Count -gt 0) {
                Add-Warn 'smoke-stderr.log has content' "$($stderrLines.Count) non-empty line(s); first: $($stderrLines[0])"
            }
        } catch {
            Add-Warn 'smoke-stderr.log unreadable' $_.Exception.Message
        }
    }
    if ($allClean -match 'Do not cast to com\.destroystokyo\.paper\.profile\.PlayerProfile') {
        Add-Warn 'Head-skin cast bug still present' 'log contains "Do not cast to com.destroystokyo.paper.profile.PlayerProfile"'
    }
    if ($allClean -match '(?i)Another command is being executed, waiting for it to finish') {
        Add-Warn 'LuckPerms command queueing seen' 'LP commands were queued; LP checks must find output in their sections'
    }
    Check 'Log contains >>> command sections' ($Parsed.Sections.Count -ge $MinSections) "$($Parsed.Sections.Count) sections"
}

# Hard-check a chat/no-arg listing section.
# $Expected: hashtable slug -> array of player names (only tracked players matter).
# $LegacyExpected: hashtable with keys 'high_e' / 'low_e' -> array of names or $null (absent).
function Check-Listing {
    param($Entry, [string]$Label, [string[]]$Tracked, [hashtable]$Expected,
          [switch]$AllowLegacy, [hashtable]$LegacyExpected, [switch]$ExpectPlaceholder)

    $sectionObj = if ($null -ne $Entry.PSObject.Properties['Section']) { $Entry.Section } else { $Entry }
    $lines  = @(Get-ContentLines $sectionObj)
    $rows   = New-Object 'System.Collections.Generic.List[object]'
    $bySlug = @{}
    for ($i = 0; $i -lt $lines.Count; $i++) {
        $tl = Get-TierLine $lines[$i]
        if ($null -eq $tl) { continue }
        $allMentions = @(Find-TierMentions $lines[$i])
        # Skip headers/valid-tier lists mentioning several tiers.
        if ($allMentions.Count -gt 1 -and $tl.Slug -ne 's') { continue }
        $row = [pscustomobject]@{ Slug = $tl.Slug; Index = $i; Rest = $tl.Rest; Players = @() }
        foreach ($p in $Tracked) {
            if ($lines[$i] -match "(?i)\b$([regex]::Escape($p))\b") { $row.Players = @($row.Players + $p) }
        }
        $rows.Add($row)
        if (-not $bySlug.ContainsKey($tl.Slug)) { $bySlug[$tl.Slug] = @() }
        $bySlug[$tl.Slug] = @($bySlug[$tl.Slug] + $row)
    }

    $knownRows = @($rows | Where-Object { $AllSlugs -contains $_.Slug })
    $missing = @($AllSlugs | Where-Object { -not $bySlug.ContainsKey($_) })
    Check "$Label : all 12 known tier labels" ($missing.Count -eq 0) `
        $(if ($missing.Count) { "missing: $($missing -join ', ')" } else { '' })

    # Canonical order check.
    $knownSlugsInOrder = @($knownRows | ForEach-Object { $_.Slug })
    $wantOrder = $AllSlugs -join ','
    $gotOrder  = $knownSlugsInOrder -join ','
    Check "$Label : 12 tiers in canonical order" ($gotOrder -ceq $wantOrder) "got: $gotOrder"

    # Exact player placement + no duplicate players.
    $problems = New-Object 'System.Collections.Generic.List[string]'
    $seenPlayers = @{}
    foreach ($slug in $AllSlugs) {
        $actual = @()
        if ($bySlug.ContainsKey($slug)) {
            $actual = @($bySlug[$slug][0].Players | Select-Object -Unique)
        }
        $want = @()
        if ($Expected.ContainsKey($slug)) { $want = @($Expected[$slug]) }
        $actualSorted = @($actual | Sort-Object) -join ','
        $wantSorted   = @($want | Sort-Object) -join ','
        if ($actualSorted -cne $wantSorted) {
            $problems.Add("$slug expected [$wantSorted] got [$actualSorted]")
        }
        foreach ($p in $actual) {
            if ($seenPlayers.ContainsKey($p)) { $problems.Add("$p listed in multiple tiers ($($seenPlayers[$p]), $slug)") }
            else { $seenPlayers[$p] = $slug }
        }
    }
    Check "$Label : exact player placement" ($problems.Count -eq 0) ($problems -join '; ')

    $content = $lines -join "`n"
    if (-not $AllowLegacy) {
        $eMentions = @(Find-TierMentions $content | Where-Object { $_ -eq 'high_e' -or $_ -eq 'low_e' })
        Check "$Label : no High E / Low E rows" ($eMentions.Count -eq 0 -and -not ($content -match '(?i)\b(?:high|low)[ _-]?e\b')) `
            "found: $($eMentions -join ', ')"
    } else {
        if ($null -ne $LegacyExpected) {
            $lastKnownIdx = -1
            if ($knownRows.Count -gt 0) { $lastKnownIdx = $knownRows[$knownRows.Count - 1].Index }
            foreach ($legacySlug in @('high_e', 'low_e')) {
                $wantLegacy = $null
                if ($LegacyExpected.ContainsKey($legacySlug) -and $null -ne $LegacyExpected[$legacySlug]) {
                    $wantLegacy = @($LegacyExpected[$legacySlug])
                }
                $foundRows = @()
                if ($bySlug.ContainsKey($legacySlug)) { $foundRows = @($bySlug[$legacySlug]) }
                if ($null -eq $wantLegacy) {
                    Check "$Label : legacy $legacySlug row gone" ($foundRows.Count -eq 0) `
                        $(if ($foundRows.Count -gt 0) { "still present: $($foundRows[0].Rest)" } else { '' })
                } else {
                    $ok = ($foundRows.Count -eq 1)
                    $gotPlayers = @()
                    if ($ok) {
                        $gotPlayers = @($foundRows[0].Players | Select-Object -Unique | Sort-Object) -join ','
                        $ok = ($gotPlayers -ceq (@($wantLegacy | Sort-Object) -join ',')) -and
                              ($foundRows[0].Index -gt $lastKnownIdx)
                    }
                    Check "$Label : legacy $legacySlug row at bottom with [$($wantLegacy -join ',')]" $ok `
                        "found=[$gotPlayers] rowIndex=$($foundRows[0].Index) lastTierIndex=$lastKnownIdx"
                }
            }
        }
    }

    if ($ExpectPlaceholder -or $AllowLegacy) {
        $emptyRows = @($knownRows | Where-Object { $_.Rest -notmatch '[A-Za-z0-9]' })
        if ($emptyRows.Count -ge 3 -and $content -notmatch '[-*]|\b(none|empty)\b') {
            Add-Warn "$Label : empty-tier placeholder" 'no dash/placeholder seen on empty tier lines'
        }
    }
}

function Check-TierlistFile {
    param([string]$Path, [string]$Label, [hashtable]$Expected, [switch]$NoLegacyKeys)
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        Add-Fail "$Label exists" "not found: $Path"
        return
    }
    Add-Pass "$Label exists" (Split-Path -Leaf $Path)
    try {
        $raw = Get-Content -Encoding UTF8 -LiteralPath $Path -Raw
        $actualMap = Parse-Tierlist $Path
        foreach ($pw in $script:TierlistParseWarnings) { Add-Warn "$Label YAML" $pw }
        $problems = New-Object 'System.Collections.Generic.List[string]'
        foreach ($slug in $AllSlugs) {
            $want = @()
            if ($Expected.ContainsKey($slug)) { $want = @($Expected[$slug]) }
            $got  = @($actualMap[$slug])
            $wantSort = @($want | Sort-Object) -join ','
            $gotSort  = @($got | Sort-Object) -join ','
            if ($wantSort -cne $gotSort) { $problems.Add("$slug expected [$wantSort] got [$gotSort]") }
        }
        if ($NoLegacyKeys -and ($raw -match '(?im)^\s*["'']?(?:High E|Low E|high_e|low_e)["'']?\s*:')) {
            $problems.Add('old E tier key present in file')
        }
        Check "$Label matches expected end state" ($problems.Count -eq 0) ($problems -join '; ')
    } catch {
        Add-Fail "$Label parseable" $_.Exception.Message
    }
}

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
Write-Host "=== WavesRanks v1.1.1 smoke log verification ==="
Write-Host "Log A (fresh):   $LogPath"
Write-Host "Log B (upgrade): $LegacyLogPath"
Write-Host "Backup dir:      $BackupDir"
Write-Host ''

if (-not (Test-Path -LiteralPath $LogPath -PathType Leaf)) {
    Add-Fail 'Scenario A log file exists' "not found: $LogPath"
    Write-Host "`nSUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings"
    exit 1
}
if (-not (Test-Path -LiteralPath $LegacyLogPath -PathType Leaf)) {
    Add-Fail 'Scenario B log file exists' "not found: $LegacyLogPath"
    Write-Host "`nSUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings"
    exit 1
}

try { $rawLinesA = @(Get-Content -Encoding UTF8 -LiteralPath $LogPath) }
catch {
    Add-Fail 'Scenario A log readable' $_.Exception.Message
    Write-Host "`nSUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings"
    exit 1
}
try { $rawLinesB = @(Get-Content -Encoding UTF8 -LiteralPath $LegacyLogPath) }
catch {
    Add-Fail 'Scenario B log readable' $_.Exception.Message
    Write-Host "`nSUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings"
    exit 1
}

$parsedA   = Get-Sections $rawLinesA
$sectionsA = @($parsedA.Sections)
$parsedB   = Get-Sections $rawLinesB
$sectionsB = @($parsedB.Sections)

# ===========================================================================
# Scenario A - fresh install
# ===========================================================================
$script:Tag = '[A] '
Write-Host '--- Scenario A: fresh install ---'
Check-CommonStartup $LogPath $StderrPath $rawLinesA $parsedA 40

$plugins = Find-FirstSection $sectionsA 'plugins'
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

$configMsgPath = $ConfigPathA
if (-not (Test-Path -LiteralPath $configMsgPath -PathType Leaf)) { $configMsgPath = $ConfigPath }
$configMessages = @(Get-ConfigMessages $configMsgPath)
if ($configMessages.Count -gt 0) {
    Add-Pass 'Loaded config.yml messages' "$($configMessages.Count) entries from $(Split-Path -Leaf $configMsgPath)"
} else {
    Add-Warn 'config.yml messages unavailable' 'using built-in fallback markers'
}

$patSet        = Patterns-ForKey $configMessages '^(?:set-success|set-moved)$' @('(?i)\b(added|moved|set|updated|assigned|placed|now in)\b')
$patFull       = Patterns-ForKey $configMessages '^set-s-tier-full$' @('(?i)\b(full|at capacity|maximum|max|limit)\b')
$patUnknown    = Patterns-ForKey $configMessages '^unknown-tier$' @('(?i)(unknown tier|invalid tier|not a valid tier|valid tiers?)')
$patBadName    = Patterns-ForKey $configMessages '^invalid-player$' @('(?i)(invalid player|valid player name|invalid name|invalid username|player name)')
$patNotFound   = Patterns-ForKey $configMessages '^not-on-list$' @('(?i)(not on the tierlist|not on tierlist|not in the tierlist|not found|not listed)')
$patRemove     = Patterns-ForKey $configMessages '^removed$' @('(?i)\b(removed|deleted|cleared)\b')
$patReload     = Patterns-ForKey $configMessages '^reloaded$' @('(?i)reload(ed)?')
$patTagSet     = Patterns-ForKey $configMessages '^tag-set-success$' @('(?i)(gave|granted|set).{0,40}\btag\b')
$patTagAlready = Patterns-ForKey $configMessages '^tag-already-set$' @('(?i)already has.{0,40}\btag\b')
$patTagRemoved = Patterns-ForKey $configMessages '^tag-removed$' @('(?i)removed the.{0,40}\btag\b')
$patTagNotSet  = Patterns-ForKey $configMessages '^tag-not-set$' @('(?i)does not have.{0,40}\btag\b')
$patTagHeader  = Patterns-ForKey $configMessages '^tag-list-header$' @('(?i)staff tags for')
$patTagEmpty   = Patterns-ForKey $configMessages '^tag-list-empty$' @('(?i)no staff tags')
$patTagEntry   = Patterns-ForKey $configMessages '^tag-list-entry$' @('(?im)(?:^|\]\s*)-\s+')
$patTagTier    = Patterns-ForKey $configMessages '^tag-list-tier$' @('(?i)competitive tier:')
$patTagTierNo  = Patterns-ForKey $configMessages '^tag-list-tier-none$' @('(?i)competitive tier:.*none')
$patUnknownTag = Patterns-ForKey $configMessages '^unknown-tag$' @('(?i)(unknown tag|valid tags?)')
$patError      = @('(?i)(unknown tier|invalid tier|not a valid tier|invalid player|valid player name|not on the tierlist|is not on the tierlist|unknown tag)')

$ExpectedA = @{
    's'      = @('Steve', 'Alex', 'Bobby')
    'low_c'  = @('Notch')
    'high_f' = @('Chrissy')
    'sub_f'  = @('Dream')
}
$EmptyExpected = @{}

# Set feedback.
$setChecks = @(
    @{ Cmd = 'ranks set Notch high_a';    Player = 'Notch';    Tier = '(?i)\bHigh A\b|\bhigh_a\b|\bhigha\b' },
    @{ Cmd = 'ranks set Notch higha';     Player = 'Notch';    Tier = '(?i)\bHigh A\b|\bhigh_a\b|\bhigha\b' },
    @{ Cmd = 'ranks set Herobrine low_b'; Player = 'Herobrine'; Tier = '(?i)\bLow B\b|\blow_b\b|\blowb\b' },
    @{ Cmd = 'ranks set Steve s';         Player = 'Steve';    Tier = '(?i)\bS\b|\bs-tier\b|\bs tier\b' },
    @{ Cmd = 'ranks set Alex s';          Player = 'Alex';     Tier = '(?i)\bS\b|\bs-tier\b|\bs tier\b' },
    @{ Cmd = 'ranks set Bobby s';         Player = 'Bobby';    Tier = '(?i)\bS\b|\bs-tier\b|\bs tier\b' },
    @{ Cmd = 'ranks set Chrissy high_f';  Player = 'Chrissy';  Tier = '(?i)\bHigh F\b|\bhigh_f\b|\bhighf\b' },
    @{ Cmd = 'ranks set Notch low_c';     Player = 'Notch';    Tier = '(?i)\bLow C\b|\blow_c\b|\blowc\b' },
    @{ Cmd = 'ranks set Dream sub_f';     Player = 'Dream';    Tier = '(?i)\bSub F\b|\bsub_f\b|\bsubf\b' }
)
foreach ($sc in $setChecks) {
    $text = Get-NthSectionText $sectionsA $sc.Cmd 0
    if ($null -eq $text) { Add-Fail "Feedback: $($sc.Cmd)" 'command section missing from log'; continue }
    $reasons = New-Object 'System.Collections.Generic.List[string]'
    if ($null -eq (Match-Any $patSet $text)) { $reasons.Add('no success feedback') }
    if ($text -notmatch "(?i)\b$([regex]::Escape($sc.Player))\b") { $reasons.Add("player '$($sc.Player)' not mentioned") }
    if ($text -notmatch $sc.Tier) { $reasons.Add('tier label not mentioned') }
    if ($null -ne (Match-Any $patError $text)) { $reasons.Add('error text matched') }
    if ($reasons.Count -eq 0) { Add-Pass "Feedback: $($sc.Cmd)" }
    else { Add-Fail "Feedback: $($sc.Cmd)" (($reasons -join '; ') + ' | ' + (($text -split "`n" | Select-Object -First 3) -join ' / ')) }
}

# S-tier full.
$fullHit = Find-FirstSection $sectionsA 'ranks set Chrissy s'
$chrissyHighFHit = Find-FirstSection $sectionsA 'ranks set Chrissy high_f'
if ($null -eq $fullHit) {
    Add-Fail 'Feedback: ranks set Chrissy s (S full)' 'command section missing from log'
} else {
    $text = Get-SectionText $fullHit.Section
    $hasFull = ($null -ne (Match-Any $patFull $text))
    $hasS = ($text -match '(?i)\bS\b')
    $looksSuccess = ($text -match '(?i)(Chrissy\s+(?:was\s+)?(?:added|moved|set|placed)|(?:added|moved|set|placed)[^\n]*Chrissy|Chrissy[^\n]*now in)')
    Check 'Feedback: ranks set Chrissy s (S full)' ($hasFull -and $hasS -and -not $looksSuccess) `
        "full=$hasFull s=$hasS successWording=$looksSuccess | $(($text -split "`n" | Select-Object -First 3) -join ' / ')"
}
if ($null -ne $fullHit -and $null -ne $chrissyHighFHit) {
    Check 'S-full rejection happened before Chrissy set to High F' ($fullHit.Index -lt $chrissyHighFHit.Index)
} else {
    Add-Fail 'S-full rejection happened before Chrissy set to High F' 'one or both sections missing'
}

# Remove / reload / error feedback.
$text = Get-NthSectionText $sectionsA 'ranks remove Herobrine' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks remove Herobrine' 'section missing' }
else {
    Check 'Feedback: ranks remove Herobrine' ((Match-Any $patRemove $text) -and $text -match '(?i)\bHerobrine\b' -and -not (Match-Any $patNotFound $text)) `
        (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks reload' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks reload' 'section missing' }
else { Check 'Feedback: ranks reload' ($null -ne (Match-Any $patReload $text)) (($text -split "`n" | Select-Object -First 3) -join ' / ') }

foreach ($badTierCmd in @('ranks set Notch zzz', 'ranks set Notch low_e', 'ranks set Notch high_e')) {
    $text = Get-NthSectionText $sectionsA $badTierCmd 0
    if ($null -eq $text) { Add-Fail "Feedback: $badTierCmd" 'section missing'; continue }
    $hasUnknown = ($null -ne (Match-Any $patUnknown $text))
    # Check the valid-tiers list specifically: the echoed bad input (e.g. low_e)
    # is intentionally printed in "Unknown tier: low_e." and must not count.
    $validPart = ''
    if ($text -match '(?i)Valid tiers?:\s*(.*)$') { $validPart = $Matches[1] }
    if ($validPart -eq '') { $validPart = $text }
    $mentions = @(Find-TierMentions $validPart)
    $hasSubF = ($mentions -contains 'sub_f')
    $hasE = ($mentions -contains 'high_e' -or $mentions -contains 'low_e' -or $validPart -match '(?i)\b(?:high|low)[ _-]?e\b')
    Check "Feedback: $badTierCmd (unknown tier, 12-tier list)" ($hasUnknown -and $mentions.Count -ge 11 -and $hasSubF -and -not $hasE) `
        "unknownMsg=$hasUnknown subTiers=$($mentions.Count)/11 sub_f=$hasSubF legacyE=$hasE"
}
$text = Get-NthSectionText $sectionsA 'ranks set Bad-Name s' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks set Bad-Name s' 'section missing' }
else {
    $hasMsg = ($null -ne (Match-Any $patBadName $text))
    if ($hasMsg -and $text -notmatch 'Bad-Name') {
        Add-Warn 'Feedback: ranks set Bad-Name s' 'error wording present but Bad-Name not echoed'
    }
    Check 'Feedback: ranks set Bad-Name s (invalid player)' $hasMsg (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks remove Nobody' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks remove Nobody' 'section missing' }
else { Check 'Feedback: ranks remove Nobody (not on tierlist)' ($null -ne (Match-Any $patNotFound $text)) (($text -split "`n" | Select-Object -First 3) -join ' / ') }

# Chat / no-arg listings.
$listingA = @(Find-AllSections $sectionsA 'ranks') + @(Find-AllSections $sectionsA 'ranks chat')
$listingA = @($listingA | Sort-Object -Property Index)
Check 'Listing sections present' ($listingA.Count -ge 4) "$($listingA.Count) sections"
for ($i = 0; $i -lt $listingA.Count; $i++) {
    $entry = $listingA[$i]
    $want = $EmptyExpected
    if ($i -ge 2) { $want = $ExpectedA }
    $label = "Listing [$($entry.Index)] $($entry.Section.Command)"
    Check-Listing -Entry $entry -Label $label -Tracked $TrackedPlayersA -Expected $want -ExpectPlaceholder
}

# Staff tag feedback.
$tagSetChecks = @(
    @{ Cmd = 'ranks tag set Steve owner';         Player = 'Steve';   Tag = 'OWNER' },
    @{ Cmd = 'ranks tag set Notch admin';         Player = 'Notch';   Tag = 'ADMIN' },
    @{ Cmd = 'ranks tag set Alex staff';          Player = 'Alex';    Tag = 'STAFF' },
    @{ Cmd = 'ranks tag set Chrissy tier_tester'; Player = 'Chrissy'; Tag = 'TIER TESTER' },
    @{ Cmd = 'ranks tag set Dream staff';         Player = 'Dream';   Tag = 'STAFF' }
)
foreach ($tc in $tagSetChecks) {
    $text = Get-NthSectionText $sectionsA $tc.Cmd 0
    if ($null -eq $text) { Add-Fail "Tag set: $($tc.Cmd)" 'section missing'; continue }
    $ok = ($null -ne (Match-Any $patTagSet $text)) -and
          ($text -match "(?i)\b$([regex]::Escape($tc.Player))\b") -and
          ($text -match "(?i)\b$([regex]::Escape($tc.Tag))\b") -and
          ($null -eq (Match-Any $patError $text))
    Check "Tag set: $($tc.Cmd)" $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag set Steve owner' 1
if ($null -eq $text) { Add-Fail 'Tag already set: ranks tag set Steve owner' 'second section missing' }
else {
    $ok = ($null -ne (Match-Any $patTagAlready $text)) -and ($text -match '(?i)\bSteve\b') -and ($text -match '(?i)\bOWNER\b')
    Check 'Tag already set: ranks tag set Steve owner' $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag remove Alex staff' 0
if ($null -eq $text) { Add-Fail 'Tag remove: ranks tag remove Alex staff' 'section missing' }
else {
    $ok = ($null -ne (Match-Any $patTagRemoved $text)) -and ($text -match '(?i)\bAlex\b') -and ($text -match '(?i)\bSTAFF\b')
    Check 'Tag remove: ranks tag remove Alex staff' $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag remove Alex staff' 1
if ($null -eq $text) { Add-Fail 'Tag not set: ranks tag remove Alex staff' 'second section missing' }
else {
    $ok = ($null -ne (Match-Any $patTagNotSet $text)) -and ($text -match '(?i)\bAlex\b') -and ($text -match '(?i)\bSTAFF\b')
    Check 'Tag not set: ranks tag remove Alex staff' $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag list Steve' 0
if ($null -eq $text) { Add-Fail 'Tag list: Steve' 'section missing' }
else {
    $ok = ($null -ne (Match-Any $patTagHeader $text)) -and ($text -match '(?i)\bSteve\b') -and
          ($text -match '(?im)(?:^|\]\s*)-\s+OWNER\b') -and
          ($null -ne (Match-Any $patTagTier $text)) -and ($text -match '(?i)Competitive tier:\s*S\b')
    Check 'Tag list: Steve (OWNER, competitive tier S)' $ok (($text -split "`n" | Select-Object -First 6) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag list Nobody' 0
if ($null -eq $text) { Add-Fail 'Tag list: Nobody' 'section missing' }
else {
    $ok = ($null -ne (Match-Any $patTagHeader $text)) -and ($text -match '(?i)\bNobody\b') -and
          ($null -ne (Match-Any $patTagEmpty $text)) -and ($null -ne (Match-Any $patTagTierNo $text))
    Check 'Tag list: Nobody (no tags, no tier)' $ok (($text -split "`n" | Select-Object -First 5) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag list Dream' 0
if ($null -eq $text) { Add-Fail 'Tag list: Dream (after cleanup)' 'section missing' }
else {
    $ok = ($null -ne (Match-Any $patTagEmpty $text)) -and ($null -ne (Match-Any $patTagTierNo $text)) -and
          ($text -notmatch '(?im)(?:^|\]\s*)-\s+\S')
    Check 'Tag list: Dream (no tags, no tier after cleanup)' $ok (($text -split "`n" | Select-Object -First 5) -join ' / ')
}
$text = Get-NthSectionText $sectionsA 'ranks tag set Steve nope' 0
if ($null -eq $text) { Add-Fail 'Unknown tag: ranks tag set Steve nope' 'section missing' }
else {
    $validPart = ''
    if ($text -match '(?i)Valid tags:\s*(.*)$') { $validPart = $Matches[1] }
    $allTagsListed = @($StaffGroups | Where-Object { $validPart -match "\b$([regex]::Escape($_))\b" }).Count -eq $StaffGroups.Count
    $ok = ($null -ne (Match-Any $patUnknownTag $text)) -and $allTagsListed -and ($validPart -notmatch '(?i)\bnope\b')
    Check 'Unknown tag: ranks tag set Steve nope' $ok (($text -split "`n" | Select-Object -First 4) -join ' / ')
}

# LuckPerms parents by offline UUID.
function Check-LPUser {
    param([string]$Player, [string]$Uuid, [int]$Nth, [string[]]$WantTier, [string[]]$WantStaff, [string]$Label)
    $cmd = "lp user $Uuid parent info"
    $text = Get-NthSectionText $sectionsA $cmd $Nth
    if ($null -eq $text) { Add-Fail "$Label" "section missing (occurrence $Nth): $cmd"; return }
    $gotComp = @($CompetitiveGroups | Where-Object { $text -match "\b$([regex]::Escape($_))\b" })
    $gotStaff = @($StaffGroups | Where-Object { $text -match "\b$([regex]::Escape($_))\b" })
    $compOk = ((@($gotComp | Sort-Object) -join ',') -ceq (@($WantTier | Sort-Object) -join ','))
    $staffOk = ((@($gotStaff | Sort-Object) -join ',') -ceq (@($WantStaff | Sort-Object) -join ','))
    Check $Label ($compOk -and $staffOk) `
        "tier=[$($gotComp -join ',')] staff=[$($gotStaff -join ',')] | $(($text -split "`n" | Select-Object -First 6) -join ' / ')"
}

Check-LPUser 'Steve'   '5627dd98-e6be-3c21-b8a8-e92344183641' 0 @('tier_s')       @('owner')       'LP UUID: Steve -> tier_s + owner'
Check-LPUser 'Notch'   'b50ad385-829d-3141-a216-7e7d7539ba7f' 0 @('tier_low_c')  @('admin')       'LP UUID: Notch -> tier_low_c + admin'
Check-LPUser 'Chrissy' '2f263e26-34e0-3424-8d00-ab1599a44a33' 0 @('tier_high_f') @('tier_tester') 'LP UUID: Chrissy -> tier_high_f + tier_tester'
Check-LPUser 'Alex'    '36532b5e-c442-3dbb-a24c-c7e55d0f979a' 0 @('tier_s')       @()              'LP UUID: Alex -> tier_s only'
Check-LPUser 'Dream'   'e6135a83-d680-39d6-b4be-65a3d8bb97ad' 0 @('tier_sub_f')  @('staff')       'LP UUID: Dream -> tier_sub_f + staff'
Check-LPUser 'Dream'   'e6135a83-d680-39d6-b4be-65a3d8bb97ad' 1 @()               @('staff')       'LP UUID: after ranks remove Dream -> staff, no tier_*'
Check-LPUser 'Dream'   'e6135a83-d680-39d6-b4be-65a3d8bb97ad' 2 @()               @()              'LP UUID: after ranks tag remove Dream staff -> no tier_*, no staff'

# LuckPerms group prefix text.
$lpMode = 'prefix'
if (Test-Path -LiteralPath $configMsgPath -PathType Leaf) {
    try {
        $cfgRaw = Get-Content -Encoding UTF8 -LiteralPath $configMsgPath -Raw
        if ($cfgRaw -match '(?m)^\s*mode:\s*["'']?(prefix|suffix)') { $lpMode = $Matches[1].ToLowerInvariant() }
    } catch { }
}
$GroupChecks = @(
    @{ Cmd = 'lp group tier_sub_f info';  Group = 'tier_sub_f';  Label = '\[Sub F\]' },
    @{ Cmd = 'lp group tier_s info';      Group = 'tier_s';      Label = '\[S\]' },
    @{ Cmd = 'lp group owner info';       Group = 'owner';       Label = '\[OWNER\]' },
    @{ Cmd = 'lp group tier_tester info'; Group = 'tier_tester'; Label = '\[TIER TESTER\]' }
)
foreach ($g in $GroupChecks) {
    $text = Get-NthSectionText $sectionsA $g.Cmd 0
    if ($null -eq $text) { Add-Fail "LP group: $($g.Group)" "section missing: $($g.Cmd)"; continue }
    $hasGroup = $text -match "(?i)Group Info:\s*$([regex]::Escape($g.Group))"
    if ($lpMode -eq 'suffix') { $hasTag = $text -match "(?i)Suffix:[^\n]*$($g.Label)" }
    else { $hasTag = $text -match "(?i)Prefix:[^\n]*$($g.Label)" }
    Check "LP group: $($g.Group) has [$($g.Label -replace '\\','')] $lpMode" ($hasGroup -and $hasTag) `
        "groupInfo=$hasGroup tag($lpMode)=$hasTag | $(($text -split "`n" | Select-Object -First 6) -join ' / ')"
}

# Priority check from `lp export smoke-priorities --without-users`.
$exportFile = $PriorityExportPath
if (-not (Test-Path -LiteralPath $exportFile -PathType Leaf)) {
    Add-Fail 'LP priority export file exists' "not found: $exportFile (expected smoke.ps1 to copy scenario A's LP export to the repo root)"
} else {
    try {
        $json = (Read-GzipJson $exportFile) | ConvertFrom-Json
        $expectedPriorities = @{
            'owner'       = 4000
            'admin'       = 3000
            'staff'       = 2000
            'tier_tester' = 1500
        }
        $expectedLabels = @{
            'owner'       = '[OWNER]'
            'admin'       = '[ADMIN]'
            'staff'       = '[STAFF]'
            'tier_tester' = '[TIER TESTER]'
        }
        foreach ($t in $Tiers) {
            $slug = $t.Slug
            $expectedPriorities['tier_' + $slug] = 1000
            $expectedLabels['tier_' + $slug] = '[' + $t.Label + ']'
        }
        $problems = New-Object 'System.Collections.Generic.List[string]'
        $nodeType = $lpMode
        $groupsObj = $json.groups
        if ($null -eq $groupsObj) {
            $problems.Add('no "groups" object in LP export')
        } else {
            foreach ($grpName in $expectedPriorities.Keys) {
                $prop = $groupsObj.PSObject.Properties[$grpName]
                if ($null -eq $prop) { $problems.Add("missing group $grpName in export"); continue }
                $nodes = @($prop.Value.nodes)
                $tagNodes = @($nodes | Where-Object { $_.type -eq $nodeType })
                if ($tagNodes.Count -ne 1) {
                    $problems.Add("$grpName has $($tagNodes.Count) $nodeType node(s) (expected 1)")
                    continue
                }
                # LuckPerms 5.5.103 export: key = "prefix.<priority>.<tag text>",
                # value = true. Tolerate a plain numeric key or priority property too.
                $key = [string]$tagNodes[0].key
                $prio = -1
                if ($key -match '^(?:prefix|suffix)\.(-?\d+)\.') { $prio = [int]$Matches[1] }
                elseif ($key -match '^\s*(-?\d+)\s*$') { $prio = [int]$Matches[1] }
                elseif ($null -ne $tagNodes[0].priority) { $prio = [int]$tagNodes[0].priority }
                if ($prio -ne $expectedPriorities[$grpName]) {
                    $problems.Add("$grpName priority=$prio expected=$($expectedPriorities[$grpName])")
                }
                $labelRe = [regex]::Escape($expectedLabels[$grpName])
                if ($key -notmatch $labelRe) {
                    $problems.Add("$grpName key '$key' missing label $($expectedLabels[$grpName])")
                }
            }
        }
        Check 'LP group tag priorities (export JSON)' ($problems.Count -eq 0) `
            $(if ($problems.Count) { $problems -join '; ' } else { 'owner=4000 admin=3000 staff=2000 tier_tester=1500 tier_*=1000' })
    } catch {
        Add-Fail 'LP priority export parseable' $_.Exception.Message
    }
}

# Per-user staff tier suffix check from `lp export smoke-users`.
# Scenario A final state: Steve (S + owner), Notch (Low C + admin) and
# Chrissy (High F + tier_tester) keep their staff tag prefix plus a
# per-user suffix at priority 1000; Dream and Alex had their staff tags
# removed again, so they must have no suffix nodes.
$usersExportFile = $UsersExportPath
if (-not (Test-Path -LiteralPath $usersExportFile -PathType Leaf)) {
    Add-Fail 'LP users export file exists' "not found: $usersExportFile (expected smoke.ps1 to copy scenario A's 'lp export smoke-users' file to the repo root)"
} else {
    $usersJson = $null
    try {
        $usersJson = (Read-GzipJson $usersExportFile) | ConvertFrom-Json
    } catch {
        Add-Fail 'LP users export parseable' $_.Exception.Message
    }
    if ($null -ne $usersJson) {
        if ($null -eq $usersJson.users) {
            Add-Fail 'LP users export parseable' 'no "users" object in LP export'
        } else {
            $usersObj = $usersJson.users
            Add-Pass 'LP users export parseable' "$(@($usersObj.PSObject.Properties).Count) user(s) in export"
            $expectedSuffixes = @(
                @{ Name = 'Steve';   Uuid = '5627dd98-e6be-3c21-b8a8-e92344183641'; Text = '&#a27ef5[S]' },
                @{ Name = 'Notch';   Uuid = 'b50ad385-829d-3141-a216-7e7d7539ba7f'; Text = '&#9be8a5[Low C]' },
                @{ Name = 'Chrissy'; Uuid = '2f263e26-34e0-3424-8d00-ab1599a44a33'; Text = '&#e05656[High F]' }
            )
            $noSuffixUsers = @(
                @{ Name = 'Dream'; Uuid = 'e6135a83-d680-39d6-b4be-65a3d8bb97ad' },
                @{ Name = 'Alex';  Uuid = '36532b5e-c442-3dbb-a24c-c7e55d0f979a' }
            )
            foreach ($es in $expectedSuffixes) {
                $nodes = @(Get-LPUserSuffixNodes $usersObj $es.Uuid)
                $problems = New-Object 'System.Collections.Generic.List[string]'
                if ($nodes.Count -ne 1) {
                    $problems.Add("expected 1 suffix node, found $($nodes.Count)")
                } else {
                    $key = [string]$nodes[0].key
                    $prio = -1
                    $text = ''
                    if ($key -cmatch '^suffix\.(-?\d+)\.(.*)$') {
                        $prio = [int]$Matches[1]
                        $text = $Matches[2]
                    }
                    if ($prio -ne 1000) { $problems.Add("priority=$prio expected=1000 (key='$key')") }
                    if (-not $text.Contains($es.Text)) { $problems.Add("key '$key' missing '$($es.Text)'") }
                }
                Check "LP staff suffix: $($es.Name) -> $($es.Text) at priority 1000" ($problems.Count -eq 0) `
                    $(if ($problems.Count) { $problems -join '; ' } else { '1 suffix node, priority=1000' })
            }
            foreach ($ns in $noSuffixUsers) {
                $nodes = @(Get-LPUserSuffixNodes $usersObj $ns.Uuid)
                Check "LP staff suffix: $($ns.Name) has no suffix nodes" ($nodes.Count -eq 0) `
                    $(if ($nodes.Count) { "unexpected: $($nodes.key -join '; ')" } else { '' })
            }
            $totalSuffixes = 0
            foreach ($up in $usersObj.PSObject.Properties) {
                if ($null -eq $up.Value -or $null -eq $up.Value.nodes) { continue }
                $totalSuffixes += @($up.Value.nodes | Where-Object {
                    $_.type -eq 'suffix' -and ($null -eq $_.value -or $_.value -eq $true)
                }).Count
            }
            Check 'LP staff suffix: exactly 3 suffix nodes across all users' ($totalSuffixes -eq 3) `
                "found $totalSuffixes suffix node(s)"
        }
    }
}

# Scenario A final tierlist.yml snapshot.
Check-TierlistFile $TierlistPathA 'Scenario A final tierlist.yml (smoke-tierlist-a.yml)' $ExpectedA -NoLegacyKeys

# ===========================================================================
# Scenario B - upgrade from v1.0.0
# ===========================================================================
$script:Tag = '[B] '
Write-Host ''
Write-Host '--- Scenario B: v1.0.0 upgrade ---'
Check-CommonStartup $LegacyLogPath $LegacyStderrPath $rawLinesB $parsedB 6

# Migration warnings in console log.
$warnLines = @($rawLinesB | ForEach-Object { Clean-LogLine $_ } | Where-Object { $_ -match '(?i)no longer a tier|manual reassignment' })
$warnText = $warnLines -join "`n"
$okWarn = ($warnLines.Count -ge 2) -and
          ($warnText -match '(?i)tierlist\.yml') -and
          ($warnText -match 'High E') -and ($warnText -match 'Grian') -and
          ($warnText -match 'Low E') -and ($warnText -match 'MumboJumbo') -and
          ($warnText -match '(?i)manual reassignment')
Check 'Migration warnings name both old E rows and players' $okWarn `
    "warningLines=$($warnLines.Count) | $(($warnLines | Select-Object -First 3) -join ' / ')"

# Backups.
$tlBackups = @(Get-ChildItem -LiteralPath $BackupDir -Filter 'tierlist-v1.0.0-*.yml' -File -ErrorAction SilentlyContinue |
               Sort-Object -Property LastWriteTime -Descending)
if ($tlBackups.Count -eq 0) {
    Add-Fail 'v1.0.0 tierlist backup exists' "no tierlist-v1.0.0-*.yml in $BackupDir"
} else {
    $bText = Get-Content -Encoding UTF8 -LiteralPath $tlBackups[0].FullName -Raw
    $okB = ($bText -match '(?i)High E') -and ($bText -match 'Grian') -and
           ($bText -match '(?i)Low E') -and ($bText -match 'MumboJumbo') -and
           ($bText -match '(?i)High F') -and ($bText -match 'Chrissy')
    Check 'v1.0.0 tierlist backup has old 13-tier content' $okB $tlBackups[0].Name
}
$cfgBackups = @(Get-ChildItem -LiteralPath $BackupDir -Filter 'config-v1.0.0-*.yml' -File -ErrorAction SilentlyContinue |
                Sort-Object -Property LastWriteTime -Descending)
if ($cfgBackups.Count -eq 0) {
    Add-Fail 'v1.0.0 config backup exists' "no config-v1.0.0-*.yml in $BackupDir"
} else {
    $cText = Get-Content -Encoding UTF8 -LiteralPath $cfgBackups[0].FullName -Raw
    $okC = ($cText -match 's-tier-max') -and ($cText -notmatch 'staff-tags')
    Check 'v1.0.0 config backup has old config content' $okC $cfgBackups[0].Name
}

# Feedback.
$text = Get-NthSectionText $sectionsB 'ranks set Grian high_f' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks set Grian high_f' 'section missing' }
else {
    $ok = ($null -ne (Match-Any $patSet $text)) -and ($text -match '(?i)\bGrian\b') -and
          ($text -match '(?i)\bHigh F\b|\bhigh_f\b|\bhighf\b') -and ($null -eq (Match-Any $patError $text))
    Check 'Feedback: ranks set Grian high_f' $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsB 'ranks set MumboJumbo sub_f' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks set MumboJumbo sub_f' 'section missing' }
else {
    $ok = ($null -ne (Match-Any $patSet $text)) -and ($text -match '(?i)\bMumboJumbo\b') -and
          ($text -match '(?i)\bSub F\b|\bsub_f\b|\bsubf\b') -and ($null -eq (Match-Any $patError $text))
    Check 'Feedback: ranks set MumboJumbo sub_f' $ok (($text -split "`n" | Select-Object -First 3) -join ' / ')
}
$text = Get-NthSectionText $sectionsB 'ranks reload' 0
if ($null -eq $text) { Add-Fail 'Feedback: ranks reload' 'section missing' }
else { Check 'Feedback: ranks reload' ($null -ne (Match-Any $patReload $text)) (($text -split "`n" | Select-Object -First 3) -join ' / ') }

# Chat listings.
$chatsB = @(Find-AllSections $sectionsB 'ranks chat')
Check 'Scenario B chat sections present' ($chatsB.Count -ge 3) "$($chatsB.Count) sections"
$ExpectedB0 = @{
    's'      = @('Steve', 'Alex', 'Bobby')
    'high_f' = @('Chrissy')
    'low_f'  = @('Notch')
}
$ExpectedB1 = @{
    's'      = @('Steve', 'Alex', 'Bobby')
    'high_f' = @('Chrissy', 'Grian')
    'low_f'  = @('Notch')
}
$ExpectedB2 = @{
    's'      = @('Steve', 'Alex', 'Bobby')
    'high_f' = @('Chrissy', 'Grian')
    'low_f'  = @('Notch')
    'sub_f'  = @('MumboJumbo')
}
if ($chatsB.Count -ge 1) {
    Check-Listing -Entry $chatsB[0].Section -Label 'Listing B[0] initial chat' -Tracked $TrackedPlayersB `
        -Expected $ExpectedB0 -AllowLegacy -LegacyExpected @{ 'high_e' = @('Grian'); 'low_e' = @('MumboJumbo') }
}
if ($chatsB.Count -ge 2) {
    Check-Listing -Entry $chatsB[1].Section -Label 'Listing B[1] after Grian moved' -Tracked $TrackedPlayersB `
        -Expected $ExpectedB1 -AllowLegacy -LegacyExpected @{ 'high_e' = $null; 'low_e' = @('MumboJumbo') }
}
if ($chatsB.Count -ge 3) {
    Check-Listing -Entry $chatsB[2].Section -Label 'Listing B[2] after MumboJumbo moved' -Tracked $TrackedPlayersB `
        -Expected $ExpectedB2 -AllowLegacy -LegacyExpected @{ 'high_e' = $null; 'low_e' = $null }
}

# Final tierlist.yml on disk (scenario B is last).
Check-TierlistFile $TierlistPath 'Scenario B final tierlist.yml' $ExpectedB2 -NoLegacyKeys

Write-Host ''
$script:Tag = ''
Write-Host "SUMMARY: $script:Passed passed, $script:Failed failed, $script:Warnings warnings" `
    -ForegroundColor $(if ($script:Failed -gt 0) { 'Red' } else { 'Green' })
if ($script:Failed -gt 0) { exit 1 }
exit 0
