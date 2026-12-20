param(
    [string]$TelemetryDir = "",
    [string]$Date = ""
)

$ErrorActionPreference = "Stop"

$exportRoot = Join-Path (Split-Path -Parent $PSScriptRoot) "analytics-export"
if ([string]::IsNullOrWhiteSpace($TelemetryDir)) {
    $latestTxt = Join-Path $exportRoot "latest.txt"
    if (Test-Path $latestTxt) {
        $TelemetryDir = (Get-Content $latestTxt -Raw).Trim()
    }
}
if ([string]::IsNullOrWhiteSpace($TelemetryDir) -or -not (Test-Path $TelemetryDir)) {
    throw "Telemetry directory not found. Run scripts/telemetry-pull.ps1 first."
}

$summaries = Get-ChildItem -Path $TelemetryDir -Filter "daily_summary_*.json" | Sort-Object Name
if ($summaries.Count -eq 0) {
    throw "No daily_summary_*.json files found in $TelemetryDir"
}

$targetSummaryFile = if ([string]::IsNullOrWhiteSpace($Date)) {
    $summaries | Select-Object -Last 1
} else {
    $summaries | Where-Object { $_.Name -eq "daily_summary_$Date.json" } | Select-Object -First 1
}
if (-not $targetSummaryFile) {
    throw "Summary for date '$Date' not found."
}

$summary = Get-Content $targetSummaryFile.FullName -Raw | ConvertFrom-Json
$targetDate = $summary.date

$allDays = @()
foreach ($f in $summaries) {
    try { $allDays += (Get-Content $f.FullName -Raw | ConvertFrom-Json) } catch {}
}

function Get-Median([double[]]$vals) {
    if (-not $vals -or $vals.Count -eq 0) { return 0 }
    $sorted = $vals | Sort-Object
    $mid = [int][Math]::Floor($sorted.Count / 2)
    if ($sorted.Count % 2 -eq 1) { return $sorted[$mid] }
    return [Math]::Round(($sorted[$mid - 1] + $sorted[$mid]) / 2.0, 1)
}

$otherDays = $allDays | Where-Object { $_.date -ne $targetDate } | Select-Object -Last 14
$medReal = Get-Median ($otherDays | ForEach-Object { [double]$_.realActiveScreenTimeMin })
$medUnlocks = Get-Median ($otherDays | ForEach-Object { [double]$_.unlockCount })
$medBlocks = Get-Median ($otherDays | ForEach-Object { if ($_.blockedEpisodesTotal) { [double]$_.blockedEpisodesTotal } else { [double]$_.blockedAttemptsTotal } })

$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine("# KURO OS Telemetry Report — $targetDate")
[void]$sb.AppendLine("")
[void]$sb.AppendLine("## 1. Overview & Baseline Comparison")
[void]$sb.AppendLine("| Metric | Today ($targetDate) | 14-day Median |")
[void]$sb.AppendLine("|---|---:|---:|")
[void]$sb.AppendLine("| Real active screen time (min) | $($summary.realActiveScreenTimeMin) | $medReal |")
[void]$sb.AppendLine("| System UsageStats total (min) | $($summary.totalScreenTimeMin) | - |")
[void]$sb.AppendLine("| Unlocks | $($summary.unlockCount) | $medUnlocks |")
$epTotal = if ($null -ne $summary.blockedEpisodesTotal) { $summary.blockedEpisodesTotal } else { $summary.blockedAttemptsTotal }
[void]$sb.AppendLine("| Block episodes (raw hits) | $epTotal ($($summary.blockedAttemptsTotal)) | $medBlocks |")
if ($summary.coverage) {
    [void]$sb.AppendLine("| Coverage / Data quality | $($summary.coverage.overallPct)% / $($summary.coverage.dataQualityScore) | - |")
}
if ($summary.derived) {
    [void]$sb.AppendLine("| Checking rate (<15s) | $($summary.derived.checkingRatePct)% | - |")
    [void]$sb.AppendLine("| Reopen loops (A->B->A <=30s) | $($summary.derived.reopenLoopsCount) | - |")
    [void]$sb.AppendLine("| Notification pull ratio | $($summary.derived.notifPullRatioPct)% | - |")
    [void]$sb.AppendLine("| Circumvention score | $($summary.derived.circumventionScore) | - |")
}
[void]$sb.AppendLine("")

[void]$sb.AppendLine("## 2. Hourly Timeline")
[void]$sb.AppendLine("| Hour | Coverage % | Real Min | Unlocks | Block Episodes | Top App |")
[void]$sb.AppendLine("|---|---:|---:|---:|---:|---|")
0..23 | ForEach-Object {
    $h = $_.ToString("00")
    $cov = if ($summary.coverage -and $summary.coverage.perHour.$h) { $summary.coverage.perHour.$h } else { 0 }
    $min = if ($summary.activeMinutesByHour.$h) { $summary.activeMinutesByHour.$h } else { 0 }
    $un = if ($summary.unlocksByHour.$h) { $summary.unlocksByHour.$h } else { 0 }
    $bl = if ($summary.blockedEpisodesByHour -and $summary.blockedEpisodesByHour.$h) { $summary.blockedEpisodesByHour.$h } elseif ($summary.blockedByHour.$h) { $summary.blockedByHour.$h } else { 0 }
    $topHApp = "-"
    if ($summary.appsByHour -and $summary.appsByHour.$h) {
        $props = $summary.appsByHour.$h.PSObject.Properties | Sort-Object Value -Descending | Select-Object -First 1
        if ($props) { $topHApp = "$($props.Name) ($($props.Value)m)" }
    }
    if ($cov -gt 0 -or $min -gt 0 -or $un -gt 0 -or $bl -gt 0) {
        [void]$sb.AppendLine("| ${h}:00 | $cov% | $min | $un | $bl | $topHApp |")
    }
}
[void]$sb.AppendLine("")

[void]$sb.AppendLine("## 3. Top Apps (Real Sessions vs System Buckets)")
[void]$sb.AppendLine("| Package | Real Min |")
[void]$sb.AppendLine("|---|---:|")
$summary.topAppsMin.PSObject.Properties | ForEach-Object {
    [void]$sb.AppendLine("| $($_.Name) | $($_.Value) |")
}
[void]$sb.AppendLine("")

if ($summary.categoriesMin) {
    [void]$sb.AppendLine("## 4. Categories (Real Min)")
    $summary.categoriesMin.PSObject.Properties | ForEach-Object {
        [void]$sb.AppendLine("- **$($_.Name):** $($_.Value) min")
    }
    [void]$sb.AppendLine("")
}

if ($summary.derived -and $summary.derived.blockSubstitution) {
    [void]$sb.AppendLine("## 5. Block Substitution (post_block_action <=120s)")
    $summary.derived.blockSubstitution.PSObject.Properties | ForEach-Object {
        [void]$sb.AppendLine("- $($_.Name): $($_.Value)")
    }
    [void]$sb.AppendLine("")
}

if ($summary.notifications) {
    [void]$sb.AppendLine("## 6. Notifications")
    [void]$sb.AppendLine("- Posted: $($summary.notifications.postedTotal), Clicked: $($summary.notifications.clickedTotal), Dismissed: $($summary.notifications.dismissedTotal)")
    $summary.notifications.topPackages.PSObject.Properties | ForEach-Object {
        [void]$sb.AppendLine("  - $($_.Name): $($_.Value)")
    }
    [void]$sb.AppendLine("")
}

if ($summary.interactions) {
    [void]$sb.AppendLine("## 7. Interactions")
    [void]$sb.AppendLine("- Clicks: $($summary.interactions.totalClicks), LongClicks: $($summary.interactions.totalLongClicks), Scrolls: $($summary.interactions.totalScrolls), TextEdits: $($summary.interactions.totalTextEdits)")
    [void]$sb.AppendLine("")
}

if ($summary.browserStats) {
    [void]$sb.AppendLine("## 8. KURO Browser")
    [void]$sb.AppendLine("- Total site time: $($summary.browserStats.totalSiteTimeSec)s, Visits: $($summary.browserStats.totalVisits), Blocked: $($summary.browserStats.blockedRequests), PDFs: $($summary.browserStats.pdfOpens), Downloads: $($summary.browserStats.downloadsStarted), Payment redirects: $($summary.browserStats.paymentRedirects)")
    if ($summary.browserStats.topPaths) {
        $summary.browserStats.topPaths.PSObject.Properties | ForEach-Object {
            [void]$sb.AppendLine("  - $($_.Name): $($_.Value)s")
        }
    }
    [void]$sb.AppendLine("")
}

[void]$sb.AppendLine("## 9. Rituals, Night & Tamper")
[void]$sb.AppendLine("- Alarms: rings=$($summary.alarms.rings), dismissals=$($summary.alarms.dismissals), preCompletions=$($summary.alarms.preCompletions), wrongAttempts=$($summary.alarms.wrongAttempts)")
[void]$sb.AppendLine("- Night: activations=$($summary.night.activations), restores=$($summary.night.restores), activeSec=$($summary.night.activeSec)")
[void]$sb.AppendLine("- Tamper count: $($summary.tamperCount)")
if ($summary.tamperBreakdown) {
    $summary.tamperBreakdown.PSObject.Properties | ForEach-Object {
        [void]$sb.AppendLine("  - $($_.Name): $($_.Value)")
    }
}

$reportPath = Join-Path (Split-Path -Parent $TelemetryDir) "report_$targetDate.md"
[System.IO.File]::WriteAllText($reportPath, $sb.ToString(), [System.Text.Encoding]::UTF8)
Write-Host "Generated report: $reportPath" -ForegroundColor Green
