package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Analyse.Etape;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.PaiementRepository;
import Gestion.Clinique.Samake.Repository.ReglementFactureRepository;
import Gestion.Clinique.Samake.Repository.ReglementPharmacieRepository;
import Gestion.Clinique.Samake.Hospitalisation.ReglementSejourRepository;
import Gestion.Clinique.Samake.Reeducation.ReglementReeducationRepository;
import Gestion.Clinique.Samake.Caisse.ReglementPrestationRepository;
import Gestion.Clinique.Samake.Assurance.RecouvrementRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tableau-de-bord")
@Transactional(readOnly = true)
public class TableauDeBordController {
    private static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");
    private static final int JOURS_CAISSE = 14;
    private final AnalyseRepository analyses;
    private final PaiementRepository paiements;
    private final ReglementFactureRepository reglements;
    private final ReglementPharmacieRepository pharmacie;
    private final ReglementSejourRepository hospitalisation;
    private final RecouvrementRepository organismes;
    private final ReglementReeducationRepository reeducation;
    private final ReglementPrestationRepository prestations;

    public TableauDeBordController(AnalyseRepository analyses, PaiementRepository paiements,
                                   ReglementFactureRepository reglements, ReglementPharmacieRepository pharmacie,
                                   ReglementSejourRepository hospitalisation, RecouvrementRepository organismes,
                                   ReglementReeducationRepository reeducation, ReglementPrestationRepository prestations) {
        this.reeducation = reeducation;
        this.prestations = prestations;
        this.organismes = organismes;
        this.pharmacie = pharmacie;
        this.hospitalisation = hospitalisation;
        this.analyses = analyses;
        this.paiements = paiements;
        this.reglements = reglements;
    }

    @ModuleRequis(ModuleStructure.LABORATOIRE)
    @GetMapping("/laboratoire")
    public Map<Etape, Long> laboratoire(@org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        EnumMap<Etape, Long> totaux = new EnumMap<>(Etape.class);
        for (Etape etape : Etape.values()) totaux.put(etape, 0L);
        // Un médecin ne voit que les demandes qu'il a faites, comme dans le laboratoire.
        Long prescripteur = Gestion.Clinique.Samake.Service.LaboratoireService.prescripteurSeul(moi);
        (prescripteur == null ? analyses.compterParEtape() : analyses.compterParEtapePour(prescripteur)).forEach(ligne -> totaux.put(ligne.getEtape(), ligne.getTotal()));
        return totaux;
    }

    @ModuleRequis(ModuleStructure.ACCUEIL)
    @GetMapping("/caisse")
    public List<JourCaisse> caisse() {
        LocalDate dernierJour = LocalDate.now(BAMAKO);
        LocalDate premierJour = dernierJour.minusDays(JOURS_CAISSE - 1);
        Instant debut = premierJour.atStartOfDay(BAMAKO).toInstant();
        Instant fin = dernierJour.plusDays(1).atStartOfDay(BAMAKO).toInstant();
        Map<LocalDate, Double> totaux = new LinkedHashMap<>();
        premierJour.datesUntil(dernierJour.plusDays(1)).forEach(jour -> totaux.put(jour, 0.0));
        paiements.findByEstPayeTrueAndEstAnnuleFalseAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(
                        Date.from(debut), Date.from(fin))
                .forEach(p -> totaux.merge(p.getDatePaiement().toInstant().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        reglements.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
                .forEach(p -> totaux.merge(p.getDatePaiement().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        pharmacie.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
                .forEach(p -> totaux.merge(p.getDatePaiement().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        hospitalisation.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
                .forEach(p -> totaux.merge(p.getDatePaiement().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        organismes.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
                .forEach(p -> totaux.merge(p.getDatePaiement().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        reeducation.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
                .forEach(p -> totaux.merge(p.getDatePaiement().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        prestations.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(debut, fin)
                .forEach(p -> totaux.merge(p.getDatePaiement().atZone(BAMAKO).toLocalDate(),
                        (double) p.getMontant(), Double::sum));
        return totaux.entrySet().stream().map(jour -> new JourCaisse(jour.getKey(), jour.getValue())).toList();
    }

    /** Total encaissé par la structure : règlements de facture actifs et encaissements historiques. */
    @ModuleRequis(ModuleStructure.ACCUEIL)
    @GetMapping("/caisse/total")
    public double totalCaisse() {
        return paiements.totalHistorique() + reglements.totalEncaissements() + pharmacie.totalEncaissements()
                + hospitalisation.totalEncaissements() + organismes.totalEncaissements() + reeducation.totalEncaissements()
                + prestations.totalEncaissements();
    }

    public record JourCaisse(LocalDate date, double montant) {}
}
