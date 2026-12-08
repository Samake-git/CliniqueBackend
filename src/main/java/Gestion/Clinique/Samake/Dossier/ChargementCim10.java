package Gestion.Clinique.Samake.Dossier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Charge au démarrage les codes CIM-10 courants livrés avec l'application (resources/cim10).
 * Seuls les codes absents sont ajoutés : un référentiel déjà complété n'est jamais écrasé.
 */
@Component
public class ChargementCim10 {
    private static final Logger LOG = LoggerFactory.getLogger(ChargementCim10.class);
    static final String FICHIER = "cim10/cim10-courant.csv";

    private final Cim10Repository codes;

    public ChargementCim10(Cim10Repository codes) {
        this.codes = codes;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void charger() {
        Set<String> presents = new HashSet<>(codes.codes());
        List<Cim10> nouveaux = new ArrayList<>();
        try (BufferedReader lecteur = new BufferedReader(new InputStreamReader(
                new ClassPathResource(FICHIER).getInputStream(), StandardCharsets.UTF_8))) {
            lecteur.readLine();
            String ligne;
            while ((ligne = lecteur.readLine()) != null) {
                int separateur = ligne.indexOf(';');
                if (separateur <= 0) continue;
                String code = ligne.substring(0, separateur).strip().toUpperCase();
                String libelle = ligne.substring(separateur + 1).strip();
                if (!libelle.isEmpty() && presents.add(code)) nouveaux.add(new Cim10(code, libelle));
            }
        } catch (IOException e) {
            LOG.warn("Référentiel CIM-10 illisible : {}", e.getMessage());
            return;
        }
        if (!nouveaux.isEmpty()) {
            codes.saveAll(nouveaux);
            LOG.info("Référentiel CIM-10 : {} code(s) ajouté(s).", nouveaux.size());
        }
    }
}
