package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Abonnement.FactureAbonnement.Nature;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.TarifModule;
import Gestion.Clinique.Samake.Repository.TarifModuleRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Facturation à l'usage, comme un service cloud : chaque module peut inclure un nombre d'unités par mois
 * (franchise), puis chaque unité supplémentaire est facturée à son prix unitaire.
 *
 * <p>Le relevé du mois en cours est une estimation. Le mois écoulé est facturé à terme échu, une seule fois,
 * par l'échéancier quotidien (facture de nature {@link Nature#CONSOMMATION}).
 */
@Service
public class ConsommationService {
    static final DateTimeFormatter MOIS = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH);
    private static final String SYSTEME = "Keneyaso (relevé de consommation)";

    private final ConsommationUsageRepository usages;
    private final TarifModuleRepository tarifs;
    private final FactureAbonnementRepository factures;
    private final AbonnementService abonnements;
    private final ReglesAbonnement regles;
    private final int delaiPaiementJours;

    public ConsommationService(ConsommationUsageRepository usages, TarifModuleRepository tarifs,
                               FactureAbonnementRepository factures, AbonnementService abonnements,
                               ReglesAbonnement regles,
                               @Value("${keneyaso.consommation.delai-paiement-jours:15}") int delaiPaiementJours) {
        this.usages = usages;
        this.tarifs = tarifs;
        this.factures = factures;
        this.abonnements = abonnements;
        this.regles = regles;
        this.delaiPaiementJours = Math.max(1, delaiPaiementJours);
    }

    @Transactional(readOnly = true)
    public Vues.Consommation releve(long structureId, YearMonth mois) {
        Structure structure = abonnements.structure(structureId);
        LocalDate debut = mois.atDay(1);
        LocalDate fin = mois.atEndOfMonth();
        List<Vues.LigneConsommation> lignes = lignes(structure, debut, fin);
        long total = lignes.stream().mapToLong(Vues.LigneConsommation::montant).sum();
        List<Vues.Jour> parJour = usages.totalParJour(structureId, debut, fin).stream()
            .map(jour -> new Vues.Jour(jour.getJour(), jour.getQuantite())).toList();
        Vues.FactureResume facture = factureDuMois(structureId, debut)
            .map(f -> abonnements.resume(f, structure.getNom())).orElse(null);
        return new Vues.Consommation(mois.toString(), debut, fin, mois.equals(YearMonth.from(regles.aujourdhui())),
            lignes, total, "XOF", parJour, facture);
    }

    /**
     * Facture la consommation d'un mois terminé, si elle dépasse les unités incluses.
     * Sans effet si le mois est en cours, déjà facturé, ou entièrement couvert par le forfait.
     */
    @Transactional
    public Optional<FactureAbonnement> facturerMois(long structureId, YearMonth mois) {
        LocalDate aujourdhui = regles.aujourdhui();
        if (!mois.isBefore(YearMonth.from(aujourdhui))) return Optional.empty();
        LocalDate debut = mois.atDay(1);
        if (factureDuMois(structureId, debut).isPresent()) return Optional.empty();
        Structure structure = abonnements.structure(structureId);
        List<Vues.LigneConsommation> facturables = lignes(structure, debut, mois.atEndOfMonth()).stream()
            .filter(ligne -> ligne.montant() > 0).toList();
        if (facturables.isEmpty()) return Optional.empty();

        FactureAbonnement facture = abonnements.nouvelleFacture(Nature.CONSOMMATION, structureId, SYSTEME, aujourdhui);
        facture.setPeriodeDebut(debut);
        facture.setPeriodeFin(mois.atEndOfMonth());
        facture.setMois(0);
        facture.setDateEcheance(aujourdhui.plusDays(delaiPaiementJours));
        for (Vues.LigneConsommation ligne : facturables) {
            String designation = ligne.libelle() + " : " + ligne.quantite() + " " + ligne.unites()
                + (ligne.franchise() > 0 ? ", dont " + ligne.franchise() + " incluses" : "");
            facture.getLignes().add(new LigneFactureAbonnement(ligne.module(), designation, ligne.prixUnitaire(),
                ligne.facturable() + " × " + ligne.prixUnitaire() + " FCFA", ligne.montant()));
        }
        abonnements.enregistrer(facture);
        return Optional.of(facture);
    }

    /** Structures ayant consommé pendant le mois, à examiner pour la facturation. */
    @Transactional(readOnly = true)
    public List<Long> structuresAyantConsomme(YearMonth mois) {
        return usages.structuresActives(mois.atDay(1), mois.atEndOfMonth());
    }

    static String libelleMois(LocalDate jour) {
        return MOIS.format(jour);
    }

    private Optional<FactureAbonnement> factureDuMois(long structureId, LocalDate debut) {
        return factures.findFirstByStructureIdAndNatureAndPeriodeDebutAndStatutNot(structureId, Nature.CONSOMMATION, debut,
            FactureAbonnement.Statut.ANNULEE);
    }

    private List<Vues.LigneConsommation> lignes(Structure structure, LocalDate debut, LocalDate fin) {
        Map<ModuleStructure, Long> quantites = new EnumMap<>(ModuleStructure.class);
        usages.totalParModule(structure.getId(), debut, fin).forEach(q -> quantites.put(q.getModule(), q.getQuantite()));
        Map<ModuleStructure, TarifModule> grille = new EnumMap<>(ModuleStructure.class);
        tarifs.findAll().forEach(tarif -> grille.put(tarif.getModule(), tarif));
        List<Vues.LigneConsommation> lignes = new ArrayList<>();
        for (ModuleStructure module : ModuleStructure.values()) {
            long quantite = quantites.getOrDefault(module, 0L);
            TarifModule tarif = grille.get(module);
            long prix = tarif == null ? 0 : tarif.getPrixUnitaire();
            boolean pertinent = quantite > 0 || prix > 0 && structure.getModules().contains(module);
            if (!pertinent) continue;
            long franchise = prix > 0 ? tarif.getFranchiseMensuelle() : 0;
            long facturable = prix > 0 ? Math.max(0, quantite - franchise) : 0;
            lignes.add(new Vues.LigneConsommation(module, module.libelle(), module.unites(), quantite, franchise,
                facturable, prix, Math.multiplyExact(facturable, prix)));
        }
        return lignes;
    }
}
