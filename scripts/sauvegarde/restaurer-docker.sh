#!/bin/bash
# Remet une sauvegarde en place sur le serveur Docker. À lancer dans le dossier backend :
#   bash scripts/sauvegarde/restaurer-docker.sh sauvegardes/keneyaso-….dump sauvegardes/fichiers-….tar.gz
# La base actuelle est d'abord sauvegardée, puis REMPLACÉE par celle du fichier.
set -euo pipefail
DUMP="${1:?Indiquez le fichier .dump à restaurer}"
FICHIERS="${2:-}"
[ -s "$DUMP" ] || { echo "Fichier introuvable ou vide : $DUMP"; exit 1; }
[ -z "$FICHIERS" ] || [ -s "$FICHIERS" ] || { echo "Fichier introuvable ou vide : $FICHIERS"; exit 1; }

docker compose exec -T base pg_restore --list < "$DUMP" | grep -q "TABLE DATA" || { echo "Sauvegarde illisible, rien n'a été changé."; exit 1; }
if [ "${CONFIRMER:-}" != oui ]; then
  read -r -p "Toutes les données actuelles seront remplacées par $DUMP. Écrivez oui pour continuer : " reponse
  [ "$reponse" = oui ] || { echo "Annulé, rien n'a été changé."; exit 1; }
fi

echo "1/4 Copie de sécurité de la situation actuelle"
docker compose exec -T sauvegarde sh /sauvegarde-docker.sh maintenant

echo "2/4 Arrêt de l'application et préparation d'une base à part"
docker compose stop application
sql() { docker compose exec -T base psql -v ON_ERROR_STOP=1 -q -U keneyaso -d postgres -c "$1"; }
sql "DROP DATABASE IF EXISTS keneyaso_restauration"
sql "CREATE DATABASE keneyaso_restauration"
if ! docker compose exec -T base pg_restore -U keneyaso -d keneyaso_restauration --no-owner --exit-on-error < "$DUMP"; then
  echo "La restauration a échoué : l'ancienne base est intacte, l'application redémarre."
  docker compose start application
  exit 1
fi

echo "3/4 Mise en place"
sql "DROP DATABASE keneyaso WITH (FORCE)"
sql "ALTER DATABASE keneyaso_restauration RENAME TO keneyaso"
if [ -n "$FICHIERS" ]; then
  docker compose run --rm -T --no-deps -u root --entrypoint sh application \
    -c 'tar -xzf - -C /samake/images_du_projet && chown -R keneyaso /samake/images_du_projet' < "$FICHIERS"
fi

echo "4/4 Redémarrage"
docker compose start application
echo "Terminé. Vérifiez dans l'application le dernier patient et le dernier reçu attendus."
