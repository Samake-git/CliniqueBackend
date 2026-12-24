<#
.SYNOPSIS
  Sauvegarde complète de la base PostgreSQL de Keneyaso, vérifiée, datée et conservée N jours.

.DESCRIPTION
  - Crée un fichier keneyaso-AAAA-MM-JJ_HHmm.dump (format compressé de pg_dump, restaurable avec pg_restore).
  - Vérifie que le fichier se relit (pg_restore --list) : une sauvegarde illisible est signalée en échec.
  - Copie la sauvegarde vers un second emplacement (disque USB, NAS, dossier synchronisé…) si -CopieVers est donné.
  - Supprime les sauvegardes plus anciennes que -JoursConservation, dans les deux emplacements.
  - Écrit un journal sauvegarde.log dans le dossier des sauvegardes. Code de sortie 0 = réussi, 1 = échec.

  Le mot de passe n'est jamais écrit dans ce script : PostgreSQL le lit dans le fichier
  %APPDATA%\postgresql\pgpass.conf (une ligne  hote:port:base:utilisateur:motdepasse ), ou dans PGPASSWORD.

.EXAMPLE
  .\sauvegarde-postgresql.ps1 -Dossier D:\Sauvegardes\Keneyaso -CopieVers E:\Keneyaso
#>
param(
    [string]$Dossier = "C:\Sauvegardes\Keneyaso",
    [string]$CopieVers = "",
    [int]$JoursConservation = 30,
    [string]$Base = "keneyaso",
    [string]$Hote = "localhost",
    [int]$Port = 5432,
    [string]$Utilisateur = "keneyaso",
    [string]$BinPostgres = "",
    # Logos, cachets, photos et justificatifs : ils ne sont pas dans la base.
    [string]$Fichiers = (Join-Path $PSScriptRoot "..\..\images_du_projet")
)

$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path $Dossier | Out-Null
$journal = Join-Path $Dossier "sauvegarde.log"
function Write-Journal([string]$texte) {
    $ligne = "{0}  {1}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $texte
    Add-Content -Path $journal -Value $ligne -Encoding UTF8
    Write-Output $ligne
}

function Find-PgOutil([string]$nom) {
    if ($BinPostgres) { return (Join-Path $BinPostgres "$nom.exe") }
    $commande = Get-Command "$nom.exe" -ErrorAction SilentlyContinue
    if ($commande) { return $commande.Source }
    $candidat = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\$nom.exe" -ErrorAction SilentlyContinue |
        Sort-Object { [int]($_.Directory.Parent.Name -replace '\D', '') } -Descending | Select-Object -First 1
    if ($candidat) { return $candidat.FullName }
    throw "$nom.exe introuvable : indiquez -BinPostgres 'C:\Program Files\PostgreSQL\18\bin'."
}

try {
    $pgDump = Find-PgOutil "pg_dump"
    $pgRestore = Find-PgOutil "pg_restore"
    $fichier = Join-Path $Dossier ("{0}-{1}.dump" -f $Base, (Get-Date -Format "yyyy-MM-dd_HHmm"))
    Write-Journal "Début de la sauvegarde de $Base ($Hote`:$Port) vers $fichier"

    & $pgDump --host=$Hote --port=$Port --username=$Utilisateur --no-password --format=custom --compress=6 --file=$fichier $Base
    if ($LASTEXITCODE -ne 0) { throw "pg_dump a échoué (code $LASTEXITCODE)." }

    $contenu = & $pgRestore --list $fichier
    if ($LASTEXITCODE -ne 0 -or -not ($contenu -match "TABLE DATA")) { throw "La sauvegarde ne se relit pas : fichier à ne pas utiliser." }
    $tables = @($contenu | Select-String "TABLE DATA").Count
    $taille = [math]::Round((Get-Item $fichier).Length / 1MB, 2)
    Write-Journal "Sauvegarde vérifiée : $tables tables, $taille Mo."

    if ($CopieVers) {
        New-Item -ItemType Directory -Force -Path $CopieVers | Out-Null
        Copy-Item -Path $fichier -Destination $CopieVers -Force
        Write-Journal "Copie de sécurité déposée dans $CopieVers"
    }

    if ($Fichiers -and (Test-Path $Fichiers) -and (Get-ChildItem $Fichiers | Select-Object -First 1)) {
        $archive = Join-Path $Dossier ("fichiers-{0}.zip" -f (Get-Date -Format "yyyy-MM-dd_HHmm"))
        Compress-Archive -Path (Join-Path $Fichiers "*") -DestinationPath $archive -Force
        if ($CopieVers) { Copy-Item -Path $archive -Destination $CopieVers -Force }
        Write-Journal "Logos, cachets, photos et justificatifs sauvegardés : $archive"
    } else { Write-Journal "Aucun fichier (logo, cachet, photo) à sauvegarder dans $Fichiers" }

    $limite = (Get-Date).AddDays(-$JoursConservation)
    foreach ($emplacement in @($Dossier, $CopieVers) | Where-Object { $_ }) {
        Get-ChildItem -Path $emplacement -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like "$Base-*.dump" -or $_.Name -like "fichiers-????-??-??_????.zip" } |
            Where-Object { $_.LastWriteTime -lt $limite } |
            ForEach-Object { Remove-Item $_.FullName -Force; Write-Journal "Ancienne sauvegarde supprimée : $($_.Name)" }
    }
    Write-Journal "Sauvegarde terminée avec succès."
    exit 0
}
catch {
    Write-Journal "ÉCHEC : $($_.Exception.Message)"
    exit 1
}
