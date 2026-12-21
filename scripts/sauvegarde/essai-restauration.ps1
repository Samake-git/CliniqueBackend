<#
.SYNOPSIS
  Prouve qu'une sauvegarde se restaure : la recharge dans une base d'essai temporaire, compte les données, puis supprime la base d'essai.
  À faire une fois par mois. La base réelle n'est jamais touchée.

.EXAMPLE
  .\essai-restauration.ps1 -Dossier C:\Sauvegardes\Keneyaso
#>
param(
    [string]$Dossier = "C:\Sauvegardes\Keneyaso",
    [string]$Fichier = "",
    [string]$Base = "keneyaso",
    [string]$Hote = "localhost",
    [int]$Port = 5432,
    [string]$Utilisateur = "keneyaso",
    [string]$BinPostgres = ""
)

$ErrorActionPreference = "Stop"
function Find-PgOutil([string]$nom) {
    if ($BinPostgres) { return (Join-Path $BinPostgres "$nom.exe") }
    $commande = Get-Command "$nom.exe" -ErrorAction SilentlyContinue
    if ($commande) { return $commande.Source }
    $candidat = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\$nom.exe" -ErrorAction SilentlyContinue |
        Sort-Object { [int]($_.Directory.Parent.Name -replace '\D', '') } -Descending | Select-Object -First 1
    if ($candidat) { return $candidat.FullName }
    throw "$nom.exe introuvable : indiquez -BinPostgres."
}

$psql = Find-PgOutil "psql"
$pgRestore = Find-PgOutil "pg_restore"
if (-not $Fichier) {
    $dernier = Get-ChildItem -Path $Dossier -Filter "$Base-*.dump" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $dernier) { Write-Output "Aucune sauvegarde trouvée dans $Dossier."; exit 1 }
    $Fichier = $dernier.FullName
}
$essai = "{0}_essai_restauration" -f $Base
$connexion = @("--host=$Hote", "--port=$Port", "--username=$Utilisateur", "--no-password")
Write-Output "Essai de restauration de $Fichier dans la base temporaire $essai…"
try {
    & $psql @connexion --dbname=postgres --quiet --command="DROP DATABASE IF EXISTS $essai" --command="CREATE DATABASE $essai"
    if ($LASTEXITCODE -ne 0) { throw "Impossible de créer la base d'essai (le compte doit avoir le droit CREATEDB)." }
    & $pgRestore @connexion --dbname=$essai --no-owner --exit-on-error $Fichier
    if ($LASTEXITCODE -ne 0) { throw "La restauration a échoué." }
    $tables = & $psql @connexion --dbname=$essai --tuples-only --no-align --command="SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'"
    $patients = & $psql @connexion --dbname=$essai --tuples-only --no-align --command="SELECT count(*) FROM patient"
    $version = & $psql @connexion --dbname=$essai --tuples-only --no-align --command="SELECT max(version) FROM flyway_schema_history WHERE success"
    Write-Output "RÉUSSI : $tables tables, $patients patient(s), schéma en version $version."
    $code = 0
}
catch {
    Write-Output "ÉCHEC : $($_.Exception.Message)"
    $code = 1
}
finally {
    & $psql @connexion --dbname=postgres --quiet --command="DROP DATABASE IF EXISTS $essai" | Out-Null
}
exit $code
