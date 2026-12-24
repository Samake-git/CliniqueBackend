package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
import Gestion.Clinique.Samake.Service.FacturationService.Encaissement;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;

/**
 * Les services (maternité…) déclarent ici ce que le patient doit ; la caisse seule l'encaisse. Un acte au tarif 0 ne crée
 * rien (gratuité). Un acte annulé sort de la file tant que rien n'a été payé ; sinon la dette reste et le remboursement
 * se décide à la caisse.
 */
@Service
@Transactional(readOnly = true)
public class PrestationsCaisse {
    private final PrestationCaisseRepository prestations;
    private final ReglementPrestationRepository reglements;
    private final TarifActeRepository tarifs;

    public PrestationsCaisse(PrestationCaisseRepository prestations, ReglementPrestationRepository reglements, TarifActeRepository tarifs) {
        this.prestations = prestations;
        this.reglements = reglements;
        this.tarifs = tarifs;
    }

    public long tarif(ActeTarife acte) {
        return tarifs.findByActe(acte).map(TarifActe::getMontant).orElse(0L);
    }

    public List<VueTarif> tarifs() {
        return Arrays.stream(ActeTarife.values()).map(a -> new VueTarif(a, a.libelle(), a.module().name(), tarif(a))).toList();
    }

    @Transactional
    public List<VueTarif> fixerTarifs(List<VueTarif> demandes, Long auteur) {
        if (demandes == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez les tarifs.");
        for (VueTarif demande : demandes) {
            if (demande.acte() == null || demande.montant() < 0 || demande.montant() > 100_000_000) {
                throw erreur(HttpStatus.BAD_REQUEST, "Chaque tarif doit être un montant entier en FCFA, 0 pour un acte gratuit.");
            }
            TarifActe tarif = tarifs.findByActe(demande.acte()).orElseGet(() -> tarifs.save(new TarifActe(demande.acte())));
            tarif.fixer(demande.montant(), auteur);
        }
        return tarifs();
    }

    /** Déclare (ou requalifie, tant que rien n'est payé) la dette née d'un acte. */
    @Transactional
    public void facturer(Patient patient, ActeTarife acte, String source, String detail, Long auteur) {
        long montant = tarif(acte);
        String libelle = acte.libelle() + (detail == null || detail.isBlank() ? "" : " · " + detail.strip());
        if (libelle.length() > 160) libelle = libelle.substring(0, 160);
        var existante = prestations.findBySource(source);
        if (existante.isPresent()) {
            PrestationCaisse prestation = existante.get();
            if (encaisse(prestation.getId()) > 0) return;
            if (montant <= 0) {
                if (!prestation.annulee()) prestation.annuler("Acte devenu gratuit.");
            } else {
                prestation.requalifier(acte, libelle, montant);
            }
            return;
        }
        if (montant <= 0 || patient == null) return;
        prestations.save(new PrestationCaisse(patient, acte, source, libelle, montant, auteur));
    }

    /** L'acte d'origine est annulé : la dette disparaît si rien n'a été encaissé. */
    @Transactional
    public void annuler(String source, String motif) {
        prestations.findBySource(source).ifPresent(p -> {
            if (!p.annulee() && encaisse(p.getId()) == 0) p.annuler(motif == null ? "Acte annulé." : motif);
        });
    }

    /** Prestations à régler d'un patient, ou de tous si {@code patientId} est nul. */
    public List<PrestationCaisse> aRegler(Long patientId) { return prestations.aRegler(patientId); }

    /** Ce qui est déjà encaissé pour chacune, lu en une fois. */
    public java.util.Map<Long, Long> encaisses(List<PrestationCaisse> liste) {
        if (liste.isEmpty()) return java.util.Map.of();
        return reglements.findByPrestation_IdInAndAnnuleLeIsNull(liste.stream().map(PrestationCaisse::getId).toList()).stream()
                .collect(java.util.stream.Collectors.groupingBy(r -> r.getPrestation().getId(), java.util.stream.Collectors.summingLong(ReglementPrestation::getMontant)));
    }

    public long encaisse(Long prestationId) {
        return reglements.findByPrestation_IdOrderByIdAsc(prestationId).stream().filter(r -> r.getAnnuleLe() == null)
                .mapToLong(ReglementPrestation::getMontant).sum();
    }

    public VuePrestation vue(PrestationCaisse p) { return vue(p, encaisse(p.getId())); }

    public static VuePrestation vue(PrestationCaisse p, long encaisse) {
        return new VuePrestation(p.getId(), p.getPatient().getId(), p.getActe(), p.getLibelle(), p.getMontant(), encaisse,
                p.annulee() ? 0 : Math.max(0, p.getMontant() - encaisse), p.getCreeLe(), p.annulee());
    }

    @Transactional
    public ReglementPrestation encaisser(Long prestationId, Encaissement demande, Long caissier) {
        PrestationCaisse prestation = prestations.verrouiller(prestationId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Prestation introuvable."));
        if (prestation.annulee()) throw erreur(HttpStatus.CONFLICT, "Cette prestation est annulée.");
        String reference = demande.reference().toString();
        var precedent = reglements.findFirstByReferenceSaisie(reference);
        if (precedent.isPresent()) return precedent.get();
        long montant = demande.montant().longValueExact();
        if (montant <= 0 || montant > prestation.getMontant() - encaisse(prestationId)) {
            throw erreur(HttpStatus.CONFLICT, "Le montant dépasse le reste à payer.");
        }
        return reglements.saveAndFlush(new ReglementPrestation(prestation, reference, montant, demande.mode(), caissier,
                demande.referenceExterne()));
    }

    @Transactional
    public void annulerReglement(Long reglementId, Annulation demande, Long caissier) {
        ReglementPrestation reglement = reglements.findById(reglementId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Règlement introuvable."));
        if (reglement.getAnnuleLe() == null) reglement.annuler(caissier, demande.motif().strip());
    }

    private static ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    public record VueTarif(ActeTarife acte, String libelle, String module, long montant) {}
    public record VuePrestation(Long id, Long patientId, ActeTarife acte, String libelle, long montant, long encaisse, long reste,
                                java.time.Instant creeLe, boolean annulee) {}
}
