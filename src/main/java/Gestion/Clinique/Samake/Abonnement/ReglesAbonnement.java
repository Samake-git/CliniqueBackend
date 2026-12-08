package Gestion.Clinique.Samake.Abonnement;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Paramètres commerciaux de l'abonnement, réglables par variables d'environnement. */
@Component
public class ReglesAbonnement {
    public static final Set<Integer> DUREES_MOIS = Set.of(1, 3, 6, 12);
    public static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");

    private final int tauxTva;
    private final int fenetreRenouvellementJours;
    private final int delaiPaiementActivationJours;
    private final List<Integer> paliersRappel;
    private volatile Clock horloge;
    private final Vues.Partie emetteur;

    public ReglesAbonnement(@Value("${keneyaso.facturation.emetteur.nom:Keneyaso}") String emetteurNom,
                            @Value("${keneyaso.facturation.emetteur.adresse:Bamako, Mali}") String emetteurAdresse,
                            @Value("${keneyaso.facturation.emetteur.telephone:}") String emetteurTelephone,
                            @Value("${keneyaso.facturation.emetteur.email:}") String emetteurEmail,
                            @Value("${keneyaso.facturation.emetteur.identifiant:}") String emetteurIdentifiant,
                            @Value("${keneyaso.abonnement.tva-pourcent:0}") int tauxTva,
                            @Value("${keneyaso.abonnement.renouvellement-jours-avant:15}") int fenetreRenouvellementJours,
                            @Value("${keneyaso.abonnement.activation-delai-paiement-jours:7}") int delaiPaiementActivationJours,
                            @Value("${keneyaso.abonnement.rappels-jours:15,7,3,1,0,-1,-7}") String paliersRappel) {
        if (tauxTva < 0 || tauxTva > 100) throw new IllegalArgumentException("keneyaso.abonnement.tva-pourcent invalide");
        this.tauxTva = tauxTva;
        this.fenetreRenouvellementJours = Math.max(1, fenetreRenouvellementJours);
        this.delaiPaiementActivationJours = Math.max(1, delaiPaiementActivationJours);
        this.paliersRappel = Arrays.stream(paliersRappel.split(",")).map(String::trim).filter(s -> !s.isEmpty())
            .map(Integer::valueOf).toList();
        this.horloge = Clock.system(BAMAKO);
        this.emetteur = new Vues.Partie(emetteurNom, emetteurAdresse, emetteurTelephone, emetteurEmail, emetteurIdentifiant);
    }

    public int tauxTva() { return tauxTva; }
    public int fenetreRenouvellementJours() { return fenetreRenouvellementJours; }
    public int delaiPaiementActivationJours() { return delaiPaiementActivationJours; }
    public List<Integer> paliersRappel() { return paliersRappel; }
    public Vues.Partie emetteur() { return emetteur; }
    public LocalDate aujourdhui() { return LocalDate.now(horloge); }

    /** Réservé aux tests : fixe la date du jour. */
    void utiliserHorloge(Clock horloge) { this.horloge = horloge; }

    public long tva(long montantHt) {
        return Math.round(montantHt * tauxTva / 100.0);
    }
}
