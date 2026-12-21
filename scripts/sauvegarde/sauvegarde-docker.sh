#!/bin/sh
# Boucle de sauvegarde du service « sauvegarde » de docker-compose.yml : une sauvegarde vérifiée par jour.
set -u
HEURE="${HEURE_SAUVEGARDE:-02:00}"
JOURS="${JOURS_CONSERVATION:-30}"
DOSSIER=/sauvegardes
mkdir -p "$DOSSIER"

sauvegarder() {
  fichier="$DOSSIER/${PGDATABASE}-$(date +%Y-%m-%d_%H%M).dump"
  if pg_dump --format=custom --compress=6 --file="$fichier" \
     && pg_restore --list "$fichier" | grep -q "TABLE DATA"; then
    echo "$(date '+%F %T')  Sauvegarde vérifiée : $fichier ($(du -h "$fichier" | cut -f1))" | tee -a "$DOSSIER/sauvegarde.log"
    find "$DOSSIER" -name "${PGDATABASE}-*.dump" -mtime +"$JOURS" -print -delete | sed "s/^/$(date '+%F %T')  Supprimée : /" >> "$DOSSIER/sauvegarde.log"
  else
    echo "$(date '+%F %T')  ÉCHEC de la sauvegarde" | tee -a "$DOSSIER/sauvegarde.log"
    rm -f "$fichier"
  fi
}

while true; do
  maintenant=$(date +%s)
  cible=$(date -d "$(date +%F) $HEURE" +%s)
  [ "$cible" -le "$maintenant" ] && cible=$(date -d "$(date +%F) $HEURE 1 day" +%s)
  sleep $((cible - maintenant))
  sauvegarder
done
