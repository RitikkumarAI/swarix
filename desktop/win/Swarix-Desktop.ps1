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

function Decrypt-SaavnUrl([string]$encrypted, [string]$suffix = "_320.mp4") {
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
        return $raw.Replace("http://", "https://").Replace("preview.saavncdn.com", "aac.saavncdn.com").Replace("_96_p.mp4", $suffix).Replace("_160_p.mp4", $suffix).Replace("_320_p.mp4", $suffix).Replace("_96.mp4", $suffix).Replace("_160.mp4", $suffix).Replace("_320.mp4", $suffix)
    } catch {
        return ""
    }
}

function Normalize-ArtistToken([string]$name) {
    if (-not $name) { return "" }
    $s = $name.ToLowerInvariant().Replace("&", " ").Replace(" and ", " ").Replace(".", "").Replace("-", " ")
    $s = [Regex]::Replace($s, "\([^)]*\)", "")
    $s = [Regex]::Replace($s, "[^\p{L}\p{N}\s]", " ")
    return [Regex]::Replace($s, "\s+", " ").Trim()
}

function Get-AlbumScore($t, [string]$q) {
    $a = ("" + $t.album).ToLowerInvariant().Trim()
    $title = ("" + $t.title).ToLowerInvariant()
    $ql = ("" + $q).ToLowerInvariant()
    $spam = @("best of","all time","world music","greatest","collection","top 10","top 20","top 50","top 100","jukebox","evergreen","superhit","non stop","valentine","monsoon","sadabahar","india tour","tour hits","unwind","rewind","essentials","tribute","most played","chartbuster")
    $score = 40
    $isComp = $a.EndsWith(" hits") -or $a.Contains(" hits ")
    foreach ($w in $spam) { if ($a.Contains($w)) { $isComp = $true; break } }
    if ($isComp) { $score = -75 }
    if (-not ($ql.Contains("lofi") -or $ql.Contains("slowed") -or $ql.Contains("remix") -or $ql.Contains("instrumental") -or $ql.Contains("flute"))) {
        if ($title.Contains("lofi") -or $title.Contains("slowed") -or $title.Contains("reverb") -or $title.Contains("karaoke") -or $title.Contains("instrumental") -or $title.Contains("flute") -or $title.Contains("unplugged")) { $score -= 55 }
    }
    $m = [Regex]::Match($title, '\(from\s*["'']([^"'')]+)')
    if ($m.Success -and $m.Groups[1].Value.Length -ge 3) {
        if ($a.Contains($m.Groups[1].Value.Trim())) { $score += 65 } else { $score -= 65 }
    }
    if ($a.Contains("original motion picture") -or ($a -and $title.Contains($a))) { $score += 24 }
    if ($ql) {
        $normT = [Regex]::Replace($title.Split('(')[0], '[^\p{L}\p{N}]', '')
        $normQ = [Regex]::Replace($ql, '[^\p{L}\p{N}]', '')
        if ($normQ -and $normT -eq $normQ) { $score += 120 }
        elseif ($title.Contains($ql)) { $score += 80 }
        if ($a -eq $ql -or ("" + $t.artist).ToLowerInvariant().Contains($ql)) { $score += 45 }
    }
    return $score
}

function Parse-SaavnItem($item) {
    $enc = "" + $item.more_info.encrypted_media_url
    if (-not $enc) { $enc = "" + $item.encrypted_media_url }
    $supports320 = -not (("" + $item.more_info.'320kbps').ToLowerInvariant() -eq "false")
    $stream = Decrypt-SaavnUrl $enc $(if ($supports320) { "_320.mp4" } else { "_160.mp4" })
    if (-not $stream) { return $null }
    $dur = 195
    if ($item.more_info.duration) { $dur = [int]$item.more_info.duration }
    if ($dur -gt 0 -and $dur -lt 60) { return $null }
    $img = (("" + $item.image) -replace "^http://", "https://" -replace "-150x150", "-500x500" -replace "_150x150", "_500x500" -replace "50x50", "500x500")
    $artists = ($item.more_info.artistMap.primary_artists | ForEach-Object { $_.name }) -join ", "
    if (-not $artists) { $artists = "" + $item.subtitle }
    $album = "" + $item.more_info.album
    if (-not $album) { $album = "" + $item.title }
    $s160 = Decrypt-SaavnUrl $enc "_160.mp4"
    $s96 = Decrypt-SaavnUrl $enc "_96.mp4"
    return [PSCustomObject]@{
        id = "saavn_$($item.id)"
        title = "" + $item.title
        artist = $artists
        album = $album
        artworkUri = $img
        streamUrl = $stream
        fallbackUrls = @($s160, $s96) | Where-Object { $_ -and $_ -ne $stream }
        durationSec = $dur
        durationStr = "{0}:{1:D2}" -f [math]::Floor($dur / 60), ($dur % 60)
    }
}

$port = Get-FreePort
$prefix = "http://127.0.0.1:$port/"
$http = [System.Net.HttpListener]::new()
$http.Prefixes.Add($prefix)
$http.Start()

$client = [System.Net.Http.HttpClient]::new()
$client.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/122.0.0.0 Safari/537.36")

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
        elseif ($path -eq "/health") {
            $bytes = [System.Text.Encoding]::UTF8.GetBytes('{"ok":true,"version":"3.17"}')
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/version") {
            $bytes = [System.Text.Encoding]::UTF8.GetBytes('{"version":"3.17","build":"38"}')
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/update/check") {
            $localVer = "3.17"
            $remoteVer = $localVer
            $rTitle = "Swarix v3.17"
            $changelog = ""
            try {
                $cb = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
                $vj = ($client.GetStringAsync("https://raw.githubusercontent.com/RitikkumarAI/swarix/main/docs/version.json?cb=$cb").Result | ConvertFrom-Json)
                if ($vj.versionName) {
                    $remoteVer = ("" + $vj.versionName).TrimStart("v")
                    if ($vj.releaseTitle) { $rTitle = "" + $vj.releaseTitle }
                    if ($vj.changelog) { $changelog = "" + $vj.changelog }
                }
            } catch {}
            $hasUpd = ([version]($remoteVer -replace '[^0-9.]', '')) -gt ([version]($localVer -replace '[^0-9.]', ''))
            $outJson = (@{
                currentVersion = $localVer
                latestVersion = $remoteVer
                hasUpdate = $hasUpd
                releaseTitle = $rTitle
                changelog = $changelog
                releaseUrl = "https://github.com/RitikkumarAI/swarix/releases/latest"
            } | ConvertTo-Json -Compress)
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($outJson)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/album") {
            $aid = if ($req.QueryString["id"]) { $req.QueryString["id"] } else { "" }
            $tracks = @()
            $albTitle = if ($req.QueryString["title"]) { $req.QueryString["title"] } else { "Album" }
            $albArt = ""
            if ($aid) {
                try {
                    $dJson = ($client.GetStringAsync("https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=$aid").Result | ConvertFrom-Json)
                    if ($dJson.title) { $albTitle = "" + $dJson.title }
                    if ($dJson.image) { $albArt = (("" + $dJson.image) -replace "^http://", "https://" -replace "150x150", "500x500") }
                    foreach ($item in $dJson.list) {
                        $obj = Parse-SaavnItem $item
                        if ($obj) { $tracks += $obj }
                    }
                } catch {}
            }
            $outJson = (@{ id = $aid; title = $albTitle; artworkUri = $albArt; tracks = @($tracks) } | ConvertTo-Json -Depth 6 -Compress)
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($outJson)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/saavn") {
            $rawQ = if ($req.QueryString["q"]) { $req.QueryString["q"] } else { "" }
            $q = [Uri]::EscapeDataString($rawQ)
            $all = @()
            $albumsMeta = @()
            foreach ($p in @(1, 2)) {
                try {
                    $apiUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&q=$q&_format=json&_marker=0&api_version=4&ctx=android&n=30&p=$p"
                    $parsed = ($client.GetStringAsync($apiUrl).Result | ConvertFrom-Json)
                    foreach ($item in $parsed.results) {
                        $obj = Parse-SaavnItem $item
                        if ($obj) { $all += $obj }
                    }
                } catch {}
            }
            try {
                $albSearch = ($client.GetStringAsync("https://www.jiosaavn.com/api.php?__call=search.getAlbumResults&q=$q&_format=json&_marker=0&api_version=4&ctx=android&n=5&p=1").Result | ConvertFrom-Json)
                foreach ($aItem in ($albSearch.results | Select-Object -First 4)) {
                    if ($aItem.id -and $aItem.title) {
                        $imgA = (("" + $aItem.image) -replace "^http://", "https://" -replace "150x150", "500x500")
                        $albumsMeta += [PSCustomObject]@{
                            id = "" + $aItem.id
                            title = "" + $aItem.title
                            subtitle = if ($aItem.more_info.music) { "" + $aItem.more_info.music } else { "Original Soundtrack" }
                            year = "" + $aItem.year
                            artworkUri = $imgA
                        }
                        if ($albumsMeta.Count -le 2) {
                            $dJson = ($client.GetStringAsync("https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=$($aItem.id)").Result | ConvertFrom-Json)
                            foreach ($li in $dJson.list) {
                                $obj = Parse-SaavnItem $li
                                if ($obj) { $all += $obj }
                            }
                        }
                    }
                }
            } catch {}
            $byKey = @{}
            $keys = New-Object System.Collections.Generic.List[string]
            foreach ($t in $all) {
                $k = [Regex]::Replace(($t.title.ToLowerInvariant() -split "\(from")[0], "[^\p{L}\p{N}]", "")
                if (-not $byKey.ContainsKey($k)) {
                    $byKey[$k] = $t
                    $keys.Add($k)
                } elseif ((Get-AlbumScore $t $rawQ) -gt (Get-AlbumScore $byKey[$k] $rawQ)) {
                    $byKey[$k] = $t
                }
            }
            $tracks = $keys | ForEach-Object { $byKey[$_] } | Sort-Object { -(Get-AlbumScore $_ $rawQ) }
            $outJson = (@{ tracks = @($tracks); albums = @($albumsMeta) } | ConvertTo-Json -Depth 6 -Compress)
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($outJson)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/artist") {
            $rawName = if ($req.QueryString["name"]) { $req.QueryString["name"] } else { "" }
            $q = [Uri]::EscapeDataString($rawName)
            $tNorm = Normalize-ArtistToken $rawName
            $portrait = ""
            $songs = @()
            try {
                $aRes = ($client.GetStringAsync("https://www.jiosaavn.com/api.php?__call=search.getArtistResults&q=$q&_format=json&_marker=0&api_version=4&ctx=android&n=8&p=1").Result | ConvertFrom-Json)
                foreach ($ar in $aRes.results) {
                    if ((Normalize-ArtistToken $ar.name) -eq $tNorm) {
                        $img = (("" + $ar.image) -replace "^http://", "https://" -replace "_50x50", "_500x500" -replace "150x150", "500x500")
                        if ($img.Contains("/artists/") -and -not $img.Contains("artist-default")) { $portrait = $img }
                        break
                    }
                }
            } catch {}
            if (-not $portrait) {
                try {
                    $dz = ($client.GetStringAsync("https://api.deezer.com/search/artist?q=$q&limit=5").Result | ConvertFrom-Json)
                    foreach ($d in $dz.data) {
                        if ((Normalize-ArtistToken $d.name) -eq $tNorm -and $d.picture_xl) { $portrait = $d.picture_xl; break }
                    }
                } catch {}
            }
            try {
                $sRes = ($client.GetStringAsync("https://www.jiosaavn.com/api.php?__call=search.getResults&q=$q&_format=json&_marker=0&api_version=4&ctx=android&n=30&p=1").Result | ConvertFrom-Json)
                foreach ($item in $sRes.results) {
                    $obj = Parse-SaavnItem $item
                    if ($obj) { $songs += $obj }
                }
            } catch {}
            $outJson = (@{ name = $rawName; portraitUri = $portrait; songs = @($songs) } | ConvertTo-Json -Depth 6 -Compress)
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
            try { $jsonStr = $client.GetStringAsync("https://lrclib.net/api/get?track_name=$t&artist_name=$a").Result } catch { $jsonStr = "{}" }
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($jsonStr)
            $resp.ContentType = "application/json"
            $resp.ContentLength64 = $bytes.Length
            $resp.OutputStream.Write($bytes, 0, $bytes.Length)
        }
        elseif ($path -eq "/api/stream") {
            $target = $req.QueryString["url"]
            $msg = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Get, $target)
            if ($req.Headers["Range"]) { $msg.Headers.TryAddWithoutValidation("Range", $req.Headers["Range"]) | Out-Null }
            $up = $client.SendAsync($msg, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).Result
            $resp.StatusCode = [int]$up.StatusCode
            $resp.ContentType = $up.Content.Headers.ContentType.ToString()
            $resp.Headers.Add("Accept-Ranges", "bytes")
            if ($up.Content.Headers.ContentRange) { $resp.Headers.Add("Content-Range", $up.Content.Headers.ContentRange.ToString()) }
            $stream = $up.Content.ReadAsStreamAsync().Result
            $stream.CopyTo($resp.OutputStream)
            $stream.Dispose()
        }
        else { $resp.StatusCode = 404 }
        $resp.Close()
    } catch {}
}
