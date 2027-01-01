# scripts/desktop/try-windows.ps1: installs the .msi on a clean Windows and uses it like a person would. For CI (a throwaway
# runner with administrator rights, PowerShell 7): it edits the hosts file. Called by .github/workflows/desktop-build.yml.
#
#   scripts/desktop/try-windows.ps1 -New <new.msi> -Version <x.y.z> [-Old <older.msi> -OldVersion <x.y.z>]
#
# The same steps as try-linux.sh: an older version with its data, the update as the app does it, what is on the computer
# then, the app's pages with pictures, and removing it. ZenTask never talks to the real server here: its name leads to this
# machine, and nobody signs in.
param(
    [Parameter(Mandatory)][string]$New,
    [Parameter(Mandatory)][string]$Version,
    [string]$Old = '',
    [string]$OldVersion = '',
    [string]$Shots = 'shots'
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$PSNativeCommandUseErrorActionPreference = $true

$Repo = (Resolve-Path "$PSScriptRoot/../..").Path
$Dir = "$env:ProgramFiles\ZenTask"
$Exe = "$Dir\ZenTask.exe"
$Menu = "$env:ProgramData\Microsoft\Windows\Start Menu\Programs\ZenTask\ZenTask.lnk"
$Desktop = "$env:PUBLIC\Desktop\ZenTask.lnk"
$Data = "$env:APPDATA\ZenTask"
$Shots = (New-Item -ItemType Directory -Force $Shots).FullName
$Java = "$env:JAVA_HOME_17_X64\bin\java.exe" # Only for the data of a version that couldn't start.
Remove-Item Env:JAVA_HOME -ErrorAction SilentlyContinue
$env:PYTHONUTF8 = '1'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Windows.Forms, System.Drawing

function Step($text) { Write-Host "`n==> $text" }
function Ok($text) { Write-Host "    ok: $text" }
function Fail($text) { Write-Host "::error::$text"; exit 1 }
function Assert($condition, $text) { if (-not $condition) { Fail $text } }

function Entries {
    Get-ItemProperty 'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*' | Where-Object { $_.PSObject.Properties['DisplayName'] -and $_.DisplayName -eq 'ZenTask' }
}

# msiexec as the app starts it (/passive: a progress bar, no questions).
function Installer([string[]]$arguments, $name) {
    Start-Process msiexec -ArgumentList ($arguments + '/passive', '/norestart', '/l*v', "`"$Shots\$name.log`"") -PassThru
}
function Finish($process, $name) {
    Assert ($process.WaitForExit(300000)) "$name didn't end in 5 minutes"
    # 3010 = Windows wants a restart to finish: files were in use.
    Assert ($process.ExitCode -eq 0) "$name ended with $($process.ExitCode), see $name.log"
}

function Same-Icon($bitmap, $file) {
    $mine = (New-Object System.Drawing.Icon $file, $bitmap.Width, $bitmap.Height).ToBitmap()
    $sum = 0
    for ($x = 0; $x -lt $bitmap.Width; $x++) { for ($y = 0; $y -lt $bitmap.Height; $y++) {
        $a = $bitmap.GetPixel($x, $y); $b = $mine.GetPixel($x, $y)
        $sum += [Math]::Abs($a.R * $a.A - $b.R * $b.A) + [Math]::Abs($a.G * $a.A - $b.G * $b.A) + [Math]::Abs($a.B * $a.A - $b.B * $b.A)
    } }
    return ($sum / ($bitmap.Width * $bitmap.Height * 3 * 255)) -lt 6
}

function Check-Installed($version) {
    Step "What $version put on the computer"
    $entries = @(Entries)
    Assert ($entries.Count -eq 1) "$($entries.Count) ZenTask entries in Installed apps"
    Assert ($entries[0].DisplayVersion -eq $version) "Installed apps says $($entries[0].DisplayVersion)"
    Assert ($entries[0].Publisher -eq 'Ha Phung Quang Vu') "publisher: $($entries[0].Publisher)"
    Ok "one ZenTask $version by $($entries[0].Publisher) in Installed apps"
    $info = (Get-Item $Exe).VersionInfo
    Assert ($info.FileVersion -like "$version*") "the program says $($info.FileVersion)"
    Assert ($info.CompanyName -eq 'Ha Phung Quang Vu') "company: $($info.CompanyName)"
    $year = (Get-Date).Year
    Assert ($info.LegalCopyright -match "^© (\d{4}–)?$year Ha Phung Quang Vu$") "copyright: $($info.LegalCopyright)"
    Ok "$($info.ProductName) $($info.FileVersion), $($info.LegalCopyright)"
    $shell = New-Object -ComObject WScript.Shell
    foreach ($link in $Menu, $Desktop) {
        Assert (Test-Path $link) "no $link"
        Assert ($shell.CreateShortcut($link).TargetPath -eq $Exe) "$link leads to $($shell.CreateShortcut($link).TargetPath)"
    }
    Ok 'in the Start menu and on the desktop'
    $icon = [System.Drawing.Icon]::ExtractAssociatedIcon($Exe).ToBitmap()
    $icon.Save("$Shots\icon.png")
    Assert (Same-Icon $icon "$Repo\apps\desktop\packaging\zentask.ico") 'the program has another icon'
    Ok "ZenTask's icon"
}

function Running { Get-Process -Name ZenTask -ErrorAction SilentlyContinue }
function Window { Running | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1 }

function Picture($name) {
    $bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $image = New-Object System.Drawing.Bitmap $bounds.Width, $bounds.Height
    [System.Drawing.Graphics]::FromImage($image).CopyFromScreen(0, 0, 0, 0, $image.Size)
    $image.Save("$Shots\$name.png")
    return $image
}

Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Win {
    [StructLayout(LayoutKind.Sequential)] public struct Rect { public int Left, Top, Right, Bottom; }
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr window, out Rect rect);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr window);
}
'@

function Start-App($name, [hashtable]$environment = @{}) {
    foreach ($key in $environment.Keys) { Set-Item "Env:$key" $environment[$key] }
    Start-Process $Exe -RedirectStandardError "$Shots\$name-err.log" -RedirectStandardOutput "$Shots\$name-out.log"
    foreach ($key in $environment.Keys) { Remove-Item "Env:$key" }
    for ($i = 0; $i -lt 60 -and -not (Window); $i++) { Start-Sleep 1 }
    $window = Window
    if (-not $window -or $window.MainWindowTitle -ne 'ZenTask') {
        Picture $name | Out-Null
        Get-Content "$Shots\$name-err.log" -TotalCount 40
        Fail "$name`: $(if ($window) { "a window named $($window.MainWindowTitle)" } else { 'no window after a minute' })"
    }
    [Win]::SetForegroundWindow($window.MainWindowHandle) | Out-Null
    Start-Sleep 6
    $image = Picture $name
    $rect = New-Object Win+Rect
    [Win]::GetWindowRect($window.MainWindowHandle, [ref]$rect) | Out-Null
    # An empty window has a handful of colours, a drawn one hundreds.
    $colours = New-Object System.Collections.Generic.HashSet[int]
    for ($x = [Math]::Max(0, $rect.Left); $x -lt [Math]::Min($image.Width, $rect.Right); $x += 2) {
        for ($y = [Math]::Max(0, $rect.Top); $y -lt [Math]::Min($image.Height, $rect.Bottom); $y += 2) { $colours.Add($image.GetPixel($x, $y).ToArgb()) | Out-Null }
    }
    Assert ($colours.Count -gt 100) "$name`: the window is empty ($($colours.Count) colours)"
    Assert (-not (Select-String -Path "$Shots\$name-err.log" -Pattern 'Exception|Error:' -Quiet)) "$name`: errors while running: $(Get-Content "$Shots\$name-err.log" -TotalCount 20)"
    Ok "$name`: the window is up, $($rect.Right - $rect.Left) x $($rect.Bottom - $rect.Top), $($colours.Count) colours"
}

function Close-App {
    (Window).CloseMainWindow() | Out-Null
    for ($i = 0; $i -lt 20 -and (Running); $i++) { Start-Sleep 1 }
    Assert (-not (Running)) 'still running 20 s after its window was closed'
}

$Titles = @'
import json, sqlite3, sys
rows = sqlite3.connect(sys.argv[1]).execute("SELECT fields FROM record WHERE entity = 'task'").fetchall()
print("\n".join(sorted(json.loads(r[0])["title"] for r in rows)))
'@
function Titles { $Titles | python - "$Data\zentask.db" }

Step "A clean $((Get-CimInstance Win32_OperatingSystem).Caption)"
Add-Content "$env:SystemRoot\System32\drivers\etc\hosts" "`r`n127.0.0.1 zentask-api.vuhpquang.com`r`n::1 zentask-api.vuhpquang.com"
Clear-DnsClientCache
$server = @([System.Net.Dns]::GetHostAddresses('zentask-api.vuhpquang.com'))
Assert ($server.Count -gt 0 -and -not ($server | Where-Object { -not [System.Net.IPAddress]::IsLoopback($_) })) 'the real server is still within reach'
Ok 'the real server is out of reach'
Assert (@(Entries).Count -eq 0 -and -not (Test-Path $Data)) 'ZenTask is here already'
(New-Object -ComObject Shell.Application).MinimizeAll()

$keepRunning = $false
if ($Old) {
    Step "An older version first: $OldVersion"
    Finish (Installer @('/i', "`"$((Resolve-Path $Old).Path)`"") 'install-old') 'install-old'
    $preview = Join-Path ([System.IO.Path]::GetTempPath()) 'zentask-preview'
    $env:ZENTASK_DESKTOP_PREVIEW = '1'
    $env:ZENTASK_DESKTOP_SNAPSHOT = Join-Path ([System.IO.Path]::GetTempPath()) 'old-shots'
    if ($OldVersion -like '0.*' -or $OldVersion -eq '1.0.0') {
        # Up to 1.0.0 the installed app never started (no java.sql): the same code on a whole Java makes its data.
        Write-Host "    $OldVersion doesn't start by itself, as known: running it on a whole Java"
        $seed = Start-Process $Java -ArgumentList "`"-Dskiko.library.path=$Dir\app`"", '-cp', "`"$Dir\app\*`"", 'com.vuhpquang.zentask.desktop.MainKt' -PassThru -RedirectStandardError "$Shots\old-err.log"
    } else {
        $seed = Start-Process $Exe -PassThru -RedirectStandardError "$Shots\old-err.log"
        $keepRunning = $true
    }
    Assert ($seed.WaitForExit(120000)) "$OldVersion didn't end"
    Remove-Item Env:ZENTASK_DESKTOP_PREVIEW, Env:ZENTASK_DESKTOP_SNAPSHOT
    Assert (Test-Path "$preview\preview.db") "$OldVersion left no data: $(Get-Content "$Shots\old-err.log" -TotalCount 20)"
    New-Item -ItemType Directory -Force $Data | Out-Null
    Get-ChildItem $preview -Filter 'preview.db*' | ForEach-Object { Copy-Item $_.FullName "$Data\$($_.Name.Replace('preview.db', 'zentask.db'))" }
    $before = @(Titles)
    Assert ($before.Count -ge 8) "$OldVersion left $($before.Count) tasks"
    Ok "$($before.Count) tasks made by $OldVersion"
    Step "Updating $OldVersion to $Version as the app does it"
    if ($keepRunning) { Start-App 'old' @{ ZENTASK_DESKTOP_PREVIEW = '1' } }
} else {
    Step "Installing $Version"
}
$install = Installer @('/i', "`"$((Resolve-Path $New).Path)`"") 'install'
if ($keepRunning) {
    # The app hands over to the installer and closes 1.5 s later.
    Start-Sleep -Milliseconds 1500
    Close-App
}
Finish $install 'install'
Check-Installed $Version

Step 'Starting it'
Start-App 'first-start'
Assert (Test-Path "$Data\zentask.db") "no database in $Data"
Close-App
Ok 'closes when its window is closed'
Start-App 'about' @{ ZENTASK_DESKTOP_PREVIEW = '1'; ZENTASK_DESKTOP_OPEN = 'about' }
Close-App
$theme = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize'
if (-not (Test-Path $theme)) { New-Item -Force $theme | Out-Null }
Set-ItemProperty $theme AppsUseLightTheme 0 -Type DWord
Start-App 'about-dark' @{ ZENTASK_DESKTOP_PREVIEW = '1'; ZENTASK_DESKTOP_OPEN = 'about' }
Close-App
Set-ItemProperty $theme AppsUseLightTheme 1 -Type DWord
if ($Old) {
    Start-App 'today-after-update' @{ ZENTASK_DESKTOP_PREVIEW = '1'; ZENTASK_DESKTOP_DATA_DIR = $Data }
    Close-App
    $after = @(Titles)
    Assert (-not (Compare-Object $before $after)) 'the update changed the tasks'
    Ok "all $($after.Count) tasks of $OldVersion are still there"
} else {
    Start-App 'today' @{ ZENTASK_DESKTOP_PREVIEW = '1' }
    Close-App
}

Step 'Removing it'
Finish (Installer @('/x', @(Entries)[0].PSChildName) 'remove') 'remove'
Assert (@(Entries).Count -eq 0) 'still in Installed apps'
foreach ($path in $Dir, (Split-Path $Menu), $Desktop) { Assert (-not (Test-Path $path)) "left behind: $path" }
Assert (Test-Path "$Data\zentask.db") "the person's data went too"
Ok "gone, with both shortcuts; the person's data stays"
Write-Host "`nZenTask $Version passed."
