# Read-only exact held artifact audit. No build, no provider/account access, no publication.
param([Parameter(Mandatory=$true)][string]$OutputDir)
$ErrorActionPreference='Stop'
$repo='marcusdhaynes/ChatGPTBackup'
$source='ff05320e823817c6dd9094910c7a08240cc7de63'
$originalRun=51509162702L
$originalJob=159186138163L
$expandedRun=51510375460L
$expandedJob=159190085139L
$expandedSource='25494df98b639b7319d0e8c69b7d27f34e928e8c'
$artifact=17737401911L
$artifactSha='b7c872c21cd0396a47386789298af58b4b7223b4b5fd1da341a1dca75f97e4e9'
$artifactBytes=66580399L
$rawSha='4f9350906b38685e5a4faab52483b4115e82a711fdd7e18fa4040c65288e2ed1'
$rawBytes=72006068L
$tag='windows-factory-v1.0.0-ff05320'
$asset='ChatGPTBackup-Windows-x64-UNSIGNED-portable.exe'
if($env:GITHUB_REPOSITORY -ne $repo -or $env:GITHUB_REF -ne 'refs/heads/verify/windows-factory-release-held'){throw 'Exact repository and held branch only'}
if([string]::IsNullOrEmpty($env:GH_TOKEN)){throw 'Read-only actions token required'}
$headers=@{Authorization="Bearer $env:GH_TOKEN";Accept='application/vnd.github+json';'X-GitHub-Api-Version'='2022-11-28'}
function Api([string]$path){Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/$path" -Headers $headers -Method Get -TimeoutSec 30}
function Require([bool]$ok,[string]$message){if(-not $ok){throw $message}}
function CheckRun([long]$id,[long]$jobId,[string]$sha,[string]$branch,[string]$jobName){
 $r=Api "actions/runs/$id";$j=Api "actions/jobs/$jobId"
 Require ($r.id -eq $id -and $r.head_sha -eq $sha -and $r.head_branch -eq $branch -and $r.event -eq 'push' -and $r.status -eq 'completed' -and $r.conclusion -eq 'success') 'Original official workflow provenance mismatch'
 Require ($j.id -eq $jobId -and $j.run_id -eq $id -and $j.name -eq $jobName -and $j.status -eq 'completed' -and $j.conclusion -eq 'success') 'Exact test job not successful'
}
function Download([string]$path,[string]$out){
 # curl does not forward Authorization across foreign redirect origins by default.
 curl.exe --fail --silent --show-error --location --retry 2 --max-time 180 -H "Authorization: Bearer $env:GH_TOKEN" -H 'Accept: application/vnd.github+json' -H 'X-GitHub-Api-Version: 2022-11-28' -o $out "https://api.github.com/repos/$repo/$path"
 if($LASTEXITCODE -ne 0){throw "Authorized artifact evidence download failed: $path"}
}
function NeedMarker([string]$file,[string]$marker){
 if(-not (Select-String -LiteralPath $file -SimpleMatch $marker -Quiet)){throw "Required synthetic qualification evidence missing: $marker"}
}
function Absent([string]$p){
 $response=Invoke-WebRequest -Uri "https://api.github.com/repos/$repo/$p" -Headers $headers -Method Get -SkipHttpErrorCheck -TimeoutSec 30
 Require ($response.StatusCode -eq 404) "Reserved Windows tag/release already exists or could not verify absence: $p"
}
CheckRun $originalRun $originalJob $source 'verify/windows-offline-archive-held' 'exact-windows'
CheckRun $expandedRun $expandedJob $expandedSource 'verify/windows-offline-archive-held-zip' 'exact-held-zip'
$m=Api "actions/artifacts/$artifact"
Require ($m.id -eq $artifact -and $m.name -eq 'ChatGPTBackup-Windows-x64-UNSIGNED-HELD' -and $m.workflow_run.id -eq $originalRun -and $m.digest -eq "sha256:$artifactSha" -and $m.size_in_bytes -eq $artifactBytes -and -not $m.expired) 'Exact held artifact metadata mismatch or expired'
Absent "releases/tags/$tag"
Absent "git/ref/tags/$tag"
$temp=Join-Path $env:RUNNER_TEMP ('factory-audit-'+[guid]::NewGuid())
New-Item -ItemType Directory -Path $temp | Out-Null
try{
 $oldLog=Join-Path $temp 'original.log';$extraLog=Join-Path $temp 'expanded.log'
 Download "actions/jobs/$originalJob/logs" $oldLog
 Download "actions/jobs/$expandedJob/logs" $extraLog
 foreach($marker in @("SHA256 $rawSha; bytes $rawBytes; Authenticode NotSigned; no companion files",'PASS actual native process and exact factory URL','PASS exact synthetic local JSON import, search, conversation render, clipboard UTF-8 export bytes','PASS external navigation blocked, no remote fetch, native theme retained and archive not persisted',"Artifact ID $artifact")){NeedMarker $oldLog $marker}
 foreach($marker in @("SHA256 digest of downloaded artifact is $artifactSha",'Exact previous EXE hash and bytes verified, lone process and runtime egress firewall ready','PASS exact native ZIP import, search, active/alternate branch switching and exact clipboard text','PASS generated ZIP image decoded inline, exact color pixels','PASS real native local blob text preview bytes','PASS real native local blob image preview','PASS native Save As exact binary attachment bytes')){NeedMarker $extraLog $marker}
 $zip=Join-Path $temp 'held.zip';Download "actions/artifacts/$artifact/zip" $zip
 Require ((Get-Item -LiteralPath $zip).Length -eq $artifactBytes) 'Exact artifact ZIP size mismatch'
 Require ((Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLowerInvariant() -eq $artifactSha) 'Exact artifact ZIP digest mismatch'
 Add-Type -AssemblyName System.IO.Compression.FileSystem
 $z=[IO.Compression.ZipFile]::OpenRead($zip)
 try{
  $entries=@($z.Entries | Where-Object {$_.Name})
  Require ($entries.Count -eq 2) 'Unexpected artifact entries'
  $exeEntry=@($entries | Where-Object {$_.FullName -eq 'solo/ChatGPTBackup-Windows-x64.exe'})
  $evidenceEntry=@($entries | Where-Object {$_.FullName -eq 'evidence.txt'})
  Require ($exeEntry.Count -eq 1 -and $evidenceEntry.Count -eq 1 -and $exeEntry[0].Length -eq $rawBytes -and $evidenceEntry[0].Length -le 65536) 'Artifact entry allowlist mismatch'
  $exe=Join-Path $temp 'factory.exe'
  [IO.Compression.ZipFileExtensions]::ExtractToFile($exeEntry[0],$exe,$false)
 }finally{$z.Dispose()}
 Require ((Get-Item -LiteralPath $exe).Length -eq $rawBytes -and (Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash.ToLowerInvariant() -eq $rawSha) 'Exact executable digest/size mismatch'
 Require ((Get-AuthenticodeSignature -LiteralPath $exe).Status -eq 'NotSigned') 'Expected unsigned Authenticode status'
 $bytes=[IO.File]::ReadAllBytes($exe)
 Require ($bytes[0] -eq 0x4D -and $bytes[1] -eq 0x5A) 'Missing DOS MZ header'
 $pe=[BitConverter]::ToInt32($bytes,0x3c)
 Require ($pe -ge 64 -and $pe -lt ($bytes.Length-256)) 'Invalid PE offset'
 Require ([BitConverter]::ToUInt32($bytes,$pe) -eq 0x00004550) 'Missing PE signature'
 Require ([BitConverter]::ToUInt16($bytes,$pe+4) -eq 0x8664) 'Not AMD64/x64 PE'
 $characteristics=[BitConverter]::ToUInt16($bytes,$pe+22)
 Require (($characteristics -band 0x0002) -ne 0 -and ($characteristics -band 0x2000) -eq 0) 'Expected PE executable, not DLL'
 $optional=$pe+24
 Require ([BitConverter]::ToUInt16($bytes,$optional) -eq 0x20B) 'Expected PE32+'
 Require ([BitConverter]::ToUInt16($bytes,$optional+68) -eq 2) 'Expected Windows GUI subsystem'
 $directories=[BitConverter]::ToUInt32($bytes,$optional+108)
 Require ($directories -ge 5) 'Missing PE security directory'
 Require ([BitConverter]::ToUInt32($bytes,$optional+112+4*8) -eq 0 -and [BitConverter]::ToUInt32($bytes,$optional+112+4*8+4) -eq 0) 'Unexpected embedded PE certificate'
 $dest=New-Item -ItemType Directory -Path $OutputDir -Force
 if(@(Get-ChildItem -LiteralPath $dest.FullName -Force).Count -ne 0){throw 'Output directory is not empty'}
 Copy-Item -LiteralPath $exe -Destination (Join-Path $dest.FullName $asset)
 Require (@(Get-ChildItem -LiteralPath $dest.FullName -File).Count -eq 1) 'Unexpected runtime companion file'
 Set-Content -LiteralPath (Join-Path $dest.FullName "$asset.sha256") -Value "$rawSha  $asset" -Encoding ascii
 $audit=[ordered]@{repository=$repo;source=$source;originalRun=$originalRun;originalJob=$originalJob;expandedRun=$expandedRun;expandedJob=$expandedJob;artifactId=$artifact;artifactSha256=$artifactSha;artifactBytes=$artifactBytes;artifactExpiresAt=$m.expires_at;asset=$asset;rawSha256=$rawSha;rawBytes=$rawBytes;pe='AMD64 PE32+ Windows GUI executable';authenticode='NotSigned';runtime='installed Microsoft Edge WebView2 Runtime required; .NET runtime embedded; no companion files';tag=$tag;tagAbsentAtAudit=$true;latest=$false;draftOnly=$true;verifiedSynthetic='local JSON/ZIP import, search, active/alternate branch, exact clipboard, image/text preview, native local Save As, appearance persists, archive intentionally reimported; offline native process with runner outbound firewall';desktopUpdater='not included'}
 $audit | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $dest.FullName 'audit.json') -Encoding utf8
 Write-Host "PASS independent exact Actions ZIP and PE audit: $asset $rawBytes bytes SHA256 $rawSha; AMD64 PE32+ GUI; Authenticode NotSigned"
 Write-Host "PASS both qualified synthetic workflow runs, no runtime companions, reserved distinct release tag absent; no publication"
}finally{Remove-Item -LiteralPath $temp -Recurse -Force -ErrorAction SilentlyContinue}
