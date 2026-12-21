<#
.SYNOPSIS
  Programme la sauvegarde de Keneyaso chaque jour (tâche planifiée Windows « Keneyaso - sauvegarde quotidienne »).
  À lancer une fois, dans PowerShell ouvert en administrateur.

.EXAMPLE
  .\installer-sauvegarde-quotidienne.ps1 -Heure 02:00 -Dossier D:\Sauvegardes\Keneyaso -CopieVers E:\Keneyaso
#>
param(
    [string]$Heure = "02:00",
    [string]$Dossier = "C:\Sauvegardes\Keneyaso",
    [string]$CopieVers = "",
    [int]$JoursConservation = 30
)

$script = Join-Path $PSScriptRoot "sauvegarde-postgresql.ps1"
$arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$script`" -Dossier `"$Dossier`" -JoursConservation $JoursConservation"
if ($CopieVers) { $arguments += " -CopieVers `"$CopieVers`"" }
$action = New-ScheduledTaskAction -Execute "powershell.exe" -Argument $arguments
$declencheur = New-ScheduledTaskTrigger -Daily -At $Heure
# StartWhenAvailable : si le poste était éteint à l'heure prévue, la sauvegarde part dès qu'il redémarre.
$reglages = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 2)
Register-ScheduledTask -TaskName "Keneyaso - sauvegarde quotidienne" -Action $action -Trigger $declencheur -Settings $reglages `
    -Description "Sauvegarde vérifiée de la base Keneyaso, conservée $JoursConservation jours." -Force | Out-Null
Write-Output "Sauvegarde programmée chaque jour à $Heure dans $Dossier."
Write-Output "Pensez à créer %APPDATA%\postgresql\pgpass.conf pour le compte qui exécute la tâche (voir docs/SAUVEGARDES.md)."
