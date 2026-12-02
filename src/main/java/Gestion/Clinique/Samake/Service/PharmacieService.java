package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class PharmacieService {
    private final PrescriptionRepository prescriptions;
    private final LotPharmacieRepository lots;
    private final DelivranceRepository delivrances;
    private static final ZoneId ZONE = ZoneId.of("Africa/Bamako");

    public PharmacieService(PrescriptionRepository prescriptions, LotPharmacieRepository lots, DelivranceRepository delivrances) {
        this.prescriptions = prescriptions;
        this.lots = lots;
        this.delivrances = delivrances;
    }

    public Slice<Stock> stock(String recherche, int page, boolean disponible) {
        if (page < 0 || page > 100_000 || recherche.length() > 120) throw erreur(HttpStatus.BAD_REQUEST, "Recherche invalide.");
        var pagination = PageRequest.of(page, 30);
        Slice<LotPharmacie> trouves = disponible
                ? lots.findByProduitIgnoreCaseAndDisponibleGreaterThanAndPeremptionGreaterThanEqualOrderByPeremptionAscIdAsc(
                        recherche.strip(), 0, LocalDate.now(ZONE), pagination)
                : lots.findByProduitContainingIgnoreCaseOrderByPeremptionAscIdAsc(recherche.strip(), pagination);
        return trouves.map(Stock::new);
    }

    @Transactional
    public Stock recevoir(Reception demande, Long auteur) {
        if (demande.peremption() == null || expire(demande.peremption())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date de péremption doit permettre la mise en stock.");
        }
        int quantite = quantite(demande.quantite());
        LotPharmacie lot = new LotPharmacie(texte(demande.produit(), 120), texte(demande.presentation(), 120),
                texte(demande.numeroLot(), 60), demande.peremption(), quantite, auteur);
        try {
            return new Stock(lots.saveAndFlush(lot));
        } catch (DataIntegrityViolationException e) {
            throw erreur(HttpStatus.CONFLICT, "Ce lot est déjà enregistré.");
        }
    }

    public Ordonnance consulter(int id) {
        return vue(prescriptions.findById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable));
    }

    @Transactional
    public Ordonnance delivrer(int id, Remise demande, Long auteur) {
        Prescription ordonnance = prescriptions.findForUpdateById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable);
        if (ordonnance.getPatient() == null || demande.reference() == null || demande.lotId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez une ordonnance et un lot valides.");
        }
        int quantite = quantite(demande.quantite());
        int autorisee = quantite(demande.quantiteAutorisee());
        PrescriptionDetail detail = ordonnance.getPrescriptionDetails().stream()
                .filter(d -> d.getId() == demande.detailId()).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ligne d’ordonnance introuvable."));
        var historique = mouvements(id, detail.getId());
        String reference = demande.reference().toString();
        var precedente = historique.stream().filter(d -> reference.equals(d.getReferenceSaisie())).findFirst();
        if (precedente.isPresent()) {
            Delivrance mouvement = precedente.get();
            if (!demande.lotId().equals(mouvement.getLot().getId()) || quantite != mouvement.getQuantite()
                    || autorisee != mouvement.getQuantiteAutorisee()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà été utilisée.");
            }
            return vue(ordonnance);
        }
        LotPharmacie lot = verrouillerLot(demande.lotId());
        if (detail.getNomMedicament() == null || !detail.getNomMedicament().strip().equalsIgnoreCase(lot.getProduit())) {
            throw erreur(HttpStatus.CONFLICT, "Le nom du produit doit correspondre à la ligne de l’ordonnance.");
        }
        var active = historique.stream().filter(d -> d.getAnnuleLe() == null).findFirst();
        if (active.isPresent()) {
            Delivrance premiere = active.get();
            if (autorisee != premiere.getQuantiteAutorisee()
                    || !lot.getPresentation().equalsIgnoreCase(premiere.getLot().getPresentation())) {
                throw erreur(HttpStatus.CONFLICT, "Conservez la quantité totale et la présentation de la première délivrance.");
            }
        }
        if (quantite > autorisee - total(historique)) {
            throw erreur(HttpStatus.CONFLICT, "La quantité dépasse le reste à délivrer.");
        }
        if (expire(lot.getPeremption()) || lot.getDisponible() < quantite) {
            throw erreur(HttpStatus.CONFLICT, "Le stock de ce lot ne permet pas cette délivrance.");
        }
        lot.retirer(quantite);
        delivrances.save(new Delivrance(detail, lot, reference, quantite, autorisee, auteur));
        return vue(ordonnance);
    }

    @Transactional
    public Ordonnance annuler(int id, Long mouvementId, Correction correction, Long auteur) {
        Prescription ordonnance = prescriptions.findForUpdateById(id).orElseThrow(PharmacieService::ordonnanceIntrouvable);
        Delivrance mouvement = delivrances.findByDetail_Prescription_IdOrderByIdAsc(id).stream()
                .filter(d -> mouvementId.equals(d.getId())).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Délivrance introuvable."));
        String motif = texte(correction.motif(), 300);
        if (mouvement.getAnnuleLe() == null) {
            verrouillerLot(mouvement.getLot().getId()).restaurer(mouvement.getQuantite());
            mouvement.annuler(auteur, motif);
        }
        return vue(ordonnance);
    }

    private Ordonnance vue(Prescription ordonnance) {
        List<Delivrance> historique = delivrances.findByDetail_Prescription_IdOrderByIdAsc(ordonnance.getId());
        var lignes = ordonnance.getPrescriptionDetails().stream().map(detail -> {
            List<Delivrance> mouvements = historique.stream().filter(d -> d.getDetail().getId() == detail.getId()).toList();
            Integer autorisee = mouvements.stream().filter(d -> d.getAnnuleLe() == null)
                    .map(Delivrance::getQuantiteAutorisee).findFirst().orElse(null);
            int remise = total(mouvements);
            return new Ligne(detail.getId(), detail.getNomMedicament(), detail.getDosage(), detail.getFrequence(),
                    detail.getDuree(), detail.getInstructions(), autorisee, remise,
                    mouvements.stream().map(Mouvement::new).toList());
        }).toList();
        Patient patient = ordonnance.getPatient();
        return new Ordonnance(ordonnance.getId(), patient == null ? null : patient.getPrenom() + " " + patient.getNom(), lignes);
    }

    private List<Delivrance> mouvements(int ordonnance, int detail) {
        return delivrances.findByDetail_Prescription_IdOrderByIdAsc(ordonnance).stream()
                .filter(d -> d.getDetail().getId() == detail).toList();
    }

    private int total(List<Delivrance> historique) {
        return historique.stream().filter(d -> d.getAnnuleLe() == null).mapToInt(Delivrance::getQuantite).sum();
    }

    private LotPharmacie verrouillerLot(Long id) {
        return lots.findForUpdateById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Lot introuvable."));
    }

    private int quantite(BigDecimal nombre) {
        if (nombre == null || nombre.compareTo(BigDecimal.ONE) < 0
                || nombre.compareTo(BigDecimal.valueOf(100_000)) > 0 || nombre.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "La quantité doit être un nombre entier positif.");
        }
        return nombre.intValueExact();
    }

    private String texte(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank() || valeur.strip().length() > maximum) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les informations saisies.");
        }
        return valeur.strip();
    }

    private static boolean expire(LocalDate date) {
        return date.isBefore(LocalDate.now(ZONE));
    }

    private static ResponseStatusException ordonnanceIntrouvable() {
        return erreur(HttpStatus.NOT_FOUND, "Ordonnance introuvable.");
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) {
        return new ResponseStatusException(code, message);
    }

    public record Reception(String produit, String presentation, String numeroLot, LocalDate peremption, BigDecimal quantite) {}
    public record Remise(int detailId, Long lotId, BigDecimal quantite, BigDecimal quantiteAutorisee, UUID reference) {}
    public record Correction(String motif) {}
    public record Stock(Long id, String produit, String presentation, String numeroLot, LocalDate peremption,
                        int disponible, int quantiteInitiale, boolean expire, Instant receptionneLe, Long receptionnePar) {
        Stock(LotPharmacie lot) {
            this(lot.getId(), lot.getProduit(), lot.getPresentation(), lot.getNumeroLot(), lot.getPeremption(),
                    lot.getDisponible(), lot.getQuantiteInitiale(), PharmacieService.expire(lot.getPeremption()),
                    lot.getReceptionneLe(), lot.getReceptionnePar());
        }
    }
    public record Ordonnance(int id, String patient, List<Ligne> lignes) {}
    public record Ligne(int id, String produit, String dosage, String frequence, String duree, String instructions,
                        Integer autorisee, int remise, List<Mouvement> mouvements) {}
    public record Mouvement(Long id, String lot, String presentation, int quantite, Long auteur, Instant horodatage,
                            Instant annuleLe, Long annulePar, String motifAnnulation) {
        Mouvement(Delivrance d) {
            this(d.getId(), d.getLot().getNumeroLot(), d.getLot().getPresentation(), d.getQuantite(), d.getAuteur(),
                    d.getHorodatage(), d.getAnnuleLe(), d.getAnnulePar(), d.getMotifAnnulation());
        }
    }
}
