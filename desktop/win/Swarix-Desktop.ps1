param(
    [string]$DesktopDir = (Join-Path $PSScriptRoot "desktop")
)

Add-Type -AssemblyName System.Net.Http
$ErrorActionPreference = "SilentlyContinue"

function Get-FreePort {
    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
    $listener.Start()
    $p = $listener.LocalEndpoint.Port
    $listener.Stop()
    return $p
}

function Decrypt-SaavnUrl([string]$encrypted) {
    if ([string]::IsNullOrWhiteSpace($encrypted)) { return "" }
    try {
        $cipher = [Convert]::FromBase64String($encrypted.Trim())
        $des = [System.Security.Cryptography.DESCryptoServiceProvider]::new()
        $des.Mode = [System.Security.Cryptography.CipherMode]::ECB
        $des.Padding = [System.Security.Cryptography.PaddingMode]::PKCS7
        $keyBytes = [System.Text.Encoding]::UTF8.GetBytes("38346591")
        $dec = $des.CreateDecryptor($keyBytes, $keyBytes)
        $plainBytes = $dec.TransformFinalBlock($cipher, 0, $cipher.Length)
        $raw = [System.Text.Encoding]::UTF8.GetString($plainBytes)
        return $raw.Replace("http://", "https://").Replace("preview.saavncdn.com", "aac.saavncdn.com").Replace("_96_p.mp4", "_320.mp4").Replace("_160_p.mp4", "_320.mp4").Replace("_96.mp4", "_320.mp4").Replace("_160.mp4", "_320.mp4")
    } catch {
        return ""
    }
}

$port = Get-FreePort
$prefix = "http://127.0.0.1:$port/"
$http = [System.Net.HttpListener]::new()
$http.Prefixes.Add($prefix)
$http.Start()

$client = [System.Net.Http.HttpClient]::new()
$client.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/122.0.0.0 Safari/537.36")

# Find Edge or Chrome for dedicated borderless app window mode
$browserExe = @(
    "$env:ProgramFiles(x86)\Microsoft\Edge\Application\msedge.exe",
    "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe",
    "$env:ProgramFiles\Google\Chrome\Application\chrome.exe",
    "$env:ProgramFiles(x86)\Google\Chrome\Application\chrome.exe"
) | Where-Object { Test-Path $_ } | Select-Object -First 1

$appUrl = "${prefix}?platform=win"
if ($browserExe) {
    $dataDir = Join-Path $env:TEMP "SwarixWinProfile"
    Start-Process -FilePath $browserExe -ArgumentList "--app=$appUrl --user-data-dir=`"$dataDir`" --window-size=1380,860"
} else {
    Start-Process $appUrl
}

$lastActivity = Get-Date
while ($http.IsListening) {
    $ctxTask = $http.GetContextAsync()
    while (-not $ctxTask.AsyncWaitHandle.WaitOne(1000)) {
        if (((Get-Date) - $lastActivity).TotalMinutes -gt 240) { break }
    }
    if (-not $ctxTask.IsCompleted) { break }
    $lastActivity = Get-Date

    try {
        $ctx = $ctxTask.GetAwaiter().GetResult()
        $req = $ctx.Request
        $resp = $ctx.Response
        $resp.Headers.Add("Access-Control-Allow-Origin", "*")
        $path = $req.Url.AbsolutePath

        if ($path -eq "/" -or $path -eq "/index.html") {
            $bytes = [System.IO.File]::ReadAllBytes((Join-Path $DesktopDir "index.html"))
            $resp.ContentType = "text/html; charset=utf-8"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/logo.png") {
            $bytes = [System.IO.File]::ReadAllBytes((Join-Path $DesktopDir "logo.png"))
            $resp.ContentType = "image/png"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/saavn") {
            $rawQ = if ($req.QueryString["q"]) { $req.QueryString["q"] } else { "" }
            $q = [Uri]::EscapeDataString($rawQ)
            $apiUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=$q&_format=json&_marker=0&api_version=4&ctx=android&n=20&p=1"
            $jsonStr = $client.GetStringAsync($apiUrl).Result
            $parsed = $jsonStr | ConvertFrom-Json
            $tracks = @()
            foreach ($item in $parsed.results) {
                $stream = Decrypt-SaavnUrl $item.more_info.encrypted_media_url
                if (-not $stream) { continue }
                $img = ($item.image -replace "^http://", "https://" -replace "150x150", "500x500")
                $artists = ($item.more_info.artistMap.primary_artists | ForEach-Object { $_.name }) -join ", "
                if (-not $artists) { $artists = $item.subtitle }
                $dur = 195
                if ($item.more_info.duration) { $dur = [int]$item.more_info.duration }
                $tracks += [PSCustomObject]@{
                    id = "saavn_$($item.id)"
                    title = $item.title
                    artist = $artists
                    artworkUri = $img
                    streamUrl = $stream
                    durationSec = $dur
                    durationStr = "{0}:{1:D2}" -f [math]::Floor($dur / 60), ($dur % 60)
                }
            }
            $outJson = (@{ tracks = $tracks } | ConvertTo-Json -Depth 6 -Compress)
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($outJson)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/itunes") {
            $rawTerm = if ($req.QueryString["term"]) { $req.QueryString["term"] } else { "" }
            $term = [Uri]::EscapeDataString($rawTerm)
            $jsonStr = $client.GetStringAsync("https://itunes.apple.com/search?term=$term&country=IN&entity=song&limit=16").Result
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($jsonStr)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/lyrics") {
            $rawT = if ($req.QueryString["track"]) { $req.QueryString["track"] } else { "" }
            $rawA = if ($req.QueryString["artist"]) { $req.QueryString["artist"] } else { "" }
            $t = [Uri]::EscapeDataString($rawT)
            $a = [Uri]::EscapeDataString($rawA)
            try {
                $jsonStr = $client.GetStringAsync("https://lrclib.net/api/get?track_name=$t&artist_name=$a").Result
            } catch {
                $jsonStr = "{}"
            }
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($jsonStr)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/stream") {
            $target = $req.QueryString["url"]
            $msg = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Get, $target)
            if ($req.Headers["Range"]) { $msg.Headers.TryAddWithoutValidation("Range", $req.Headers["Range"]) | Out-Null }
            $up = $client.SendAsync($msg).Result
            $resp.StatusCode = [int]$up.StatusCode
            $resp.ContentType = $up.Content.Headers.ContentType.ToString()
            $resp.Headers.Add("Accept-Ranges", "bytes")
            if ($up.Content.Headers.ContentRange) {
                $resp.Headers.Add("Content-Range", $up.Content.Headers.ContentRange.ToString())
            }
            $bytes = $up.Content.ReadAsByteArrayAsync().Result
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        else {
            $resp.StatusCode = 404
        }
        $resp.Close()
    } catch {}
}
