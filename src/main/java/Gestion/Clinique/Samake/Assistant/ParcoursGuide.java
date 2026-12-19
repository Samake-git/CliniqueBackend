package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Guide;
import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** Guide du promoteur (direction seulement) : la prochaine étape de mise en place, établie sur les données vérifiées. */
@Component
@RequiredArgsConstructor
public class ParcoursGuide implements Parcours {
    private final CollecteurAudit collecteur;
    private final ClinicAuditEngine moteur;

    @Override public Intention intention() { return Intention.PROMOTER_GUIDE; }

    @Override public boolean autorise(Contexte u) { return u.admin(); }

    @Override public boolean sensible() { return false; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        Guide g = moteur.guide(collecteur.collecter());
        String message = "Mise en place avancée à " + g.progression() + " %. Prochaine étape : " + g.prochaineEtape().libelle()
            + " — " + g.prochaineEtape().action();
        return new Reponse(Etat.TERMINE, intention(), null, message, List.of(), null, Map.of("guide", g), g.prochaineEtape().lien());
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) { return avancer(s, null, null, u); }
}
