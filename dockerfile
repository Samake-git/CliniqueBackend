# Image Java 21 maintenue (openjdk:22 n’est plus publiée)
FROM eclipse-temurin:21-jre

# Définir le répertoire de travail dans le conteneur
WORKDIR /samake

# Copier les fichiers de votre application dans le conteneur
COPY  /target/Samake-0.0.1-SNAPSHOT.jar /samake/Samake-0.0.1-SNAPSHOT.jar

# Compte sans privilèges : une faille dans l'application ne donne pas la main sur le conteneur.
# Le dossier des logos, cachets et photos lui appartient (volume « fichiers » de docker-compose.yml).
RUN useradd --system --no-create-home keneyaso && mkdir -p /samake/images_du_projet && chown -R keneyaso /samake
USER keneyaso

# Exposer le port sur lequel l'application Spring Boot fonctionnera
EXPOSE 8080

# Commande à exécuter pour lancer l'application
# Mémoire bornée pour cohabiter avec d'autres applications Java sur un VPS de 8 Go (2 vCPU).
# Sans -Xmx, la JVM se réserve jusqu'au quart de la machine. Ajustable sans reconstruire : docker run -e JAVA_OPTS="..."
ENV JAVA_OPTS="-Xms256m -Xmx768m -XX:MaxMetaspaceSize=256m -Xss512k -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /samake/Samake-0.0.1-SNAPSHOT.jar"]
