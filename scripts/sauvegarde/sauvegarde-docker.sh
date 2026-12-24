#!/bin/sh
# Boucle de sauvegarde du service « sauvegarde » de docker-compose.yml : une sauvegarde vérifiée par jour.
set -u
# Données de santé : seul l'administrateur du serveur lit les sauvegardes.
umask 077
HEURE="${HEURE_SAUVEGARDE:-02:00}"
JOURS="${JOURS_CONSERVATION:-30}"
DOSSIER=/sauvegardes
mkdir -p "$DOSSIER"
chmod 700 "$DOSSIER"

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
  # Logos, cachets, photos et justificatifs : ils ne sont pas dans la base.
  if [ -d /fichiers ]; then
    archive="$DOSSIER/fichiers-$(date +%Y-%m-%d_%H%M).tar.gz"
    if tar -czf "$archive" -C /fichiers . && tar -tzf "$archive" > /dev/null; then
      echo "$(date '+%F %T')  Fichiers sauvegardés : $archive" | tee -a "$DOSSIER/sauvegarde.log"
      find "$DOSSIER" -name "fichiers-*.tar.gz" -mtime +"$JOURS" -print -delete | sed "s/^/$(date '+%F %T')  Supprimée : /" >> "$DOSSIER/sauvegarde.log"
    else
      echo "$(date '+%F %T')  ÉCHEC de la sauvegarde des fichiers" | tee -a "$DOSSIER/sauvegarde.log"
      rm -f "$archive"
    fi
  fi
}

# « docker compose exec sauvegarde sh /sauvegarde-docker.sh maintenant » : une sauvegarde tout de suite.
if [ "${1:-}" = maintenant ]; then sauvegarder; exit 0; fi

# Serveur éteint la nuit, ou courant coupé à cette heure-là : la sauvegarde manquée se fait dix minutes après le démarrage.
if [ -z "$(find "$DOSSIER" -name "${PGDATABASE}-*.dump" -mmin -1500)" ]; then
  sleep 600
  sauvegarder
fi

while true; do
  maintenant=$(date +%s)
  cible=$(date -d "$(date +%F) $HEURE" +%s)
  [ "$cible" -le "$maintenant" ] && cible=$(date -d "$(date +%F) $HEURE 1 day" +%s)
  sleep $((cible - maintenant))
  sauvegarder
done
