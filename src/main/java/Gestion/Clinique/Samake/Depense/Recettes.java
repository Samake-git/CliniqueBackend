package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Assurance.RecouvrementRepository;
import Gestion.Clinique.Samake.Caisse.RecuCaisse;
import Gestion.Clinique.Samake.Caisse.RecuCaisseRepository;
import Gestion.Clinique.Samake.Caisse.ReglementPrestationRepository;
import Gestion.Clinique.Samake.Hospitalisation.ReglementSejourRepository;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Reeducation.ReglementReeducationRepository;
import Gestion.Clinique.Samake.Repository.PaiementRepository;
import Gestion.Clinique.Samake.Repository.ReglementFactureRepository;
import Gestion.Clinique.Samake.Repository.ReglementPharmacieRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/** Ce que la structure a encaissé (tous services, y compris les organismes payeurs), jour par jour : pour le résultat recettes − dépenses. */
@Component
class Recettes {
    static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");

    private final PaiementRepository paiements;
    private final ReglementFactureRepository factures;
    private final ReglementPharmacieRepository pharmacie;
    private final ReglementSejourRepository sejours;
    private final RecouvrementRepository organismes;
    private final ReglementReeducationRepository reeducation;
    private final ReglementPrestationRepository prestations;
    private final RecuCaisseRepository recus;

    Recettes(PaiementRepository paiements, ReglementFactureRepository factures, ReglementPharmacieRepository pharmacie,
             ReglementSejourRepository sejours, RecouvrementRepository organismes, ReglementReeducationRepository reeducation,
             ReglementPrestationRepository prestations, RecuCaisseRepository recus) {
        this.paiements = paiements;
        this.factures = factures;
        this.pharmacie = pharmacie;
        this.sejours = sejours;
        this.organismes = organismes;
        this.reeducation = reeducation;
        this.prestations = prestations;
        this.recus = recus;
    }

    /** Recettes par jour sur [du, au]. */
    Map<LocalDate, Long> parJour(LocalDate du, LocalDate au) {
        Instant debut = du.atStartOfDay(BAMAKO).toInstant();
        Instant fin = au.plusDays(1).atStartOfDay(BAMAKO).toInstant();
        Map<LocalDate, Long> totaux = new HashMap<>();
        paiements.findByEstPayeTrueAndEstAnnuleFalseAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(Date.from(debut), Date.from(fin))
            .forEach(p -> totaux.merge(p.getDatePaiement().toInstant().atZone(BAMAKO).toLocalDate(), (long) p.getMontant(), Long::sum));
        factures.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
            .forEach(p -> totaux.merge(jour(p.getDatePaiement()), (long) p.getMontant(), Long::sum));
        pharmacie.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
            .forEach(p -> totaux.merge(jour(p.getDatePaiement()), (long) p.getMontant(), Long::sum));
        sejours.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
            .forEach(p -> totaux.merge(jour(p.getDatePaiement()), (long) p.getMontant(), Long::sum));
        organismes.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
            .forEach(p -> totaux.merge(jour(p.getDatePaiement()), (long) p.getMontant(), Long::sum));
        reeducation.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
            .forEach(p -> totaux.merge(jour(p.getDatePaiement()), (long) p.getMontant(), Long::sum));
        prestations.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
            .forEach(p -> totaux.merge(jour(p.getDatePaiement()), (long) p.getMontant(), Long::sum));
        return totaux;
    }

    /** Espèces reçues à la caisse centrale ce jour-là (reçus non annulés). */
    long especesDuJour(LocalDate jour) {
        Instant debut = jour.atStartOfDay(BAMAKO).toInstant();
        Instant fin = jour.plusDays(1).atStartOfDay(BAMAKO).toInstant();
        return recus.duJour(debut, fin).stream()
            .filter(r -> r.getAnnuleLe() == null && r.getMode() == ReglementFacture.Mode.ESPECES)
            .mapToLong(RecuCaisse::getTotal).sum();
    }

    private static LocalDate jour(Instant instant) { return instant.atZone(BAMAKO).toLocalDate(); }
}
