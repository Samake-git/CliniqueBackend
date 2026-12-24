package Gestion.Clinique.Samake.Hospitalisation;

import Gestion.Clinique.Samake.Documents.PapierEntete;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Compte rendu d'hospitalisation remis au patient à sa sortie. */
@Service
public class CompteRenduSortie {
    private final SejourRepository sejours;
    private final PlacementRepository placements;
    private final UtilisateurRepository utilisateurs;
    private final PapierEntete papier;

    public CompteRenduSortie(SejourRepository sejours, PlacementRepository placements, UtilisateurRepository utilisateurs, PapierEntete papier) {
        this.sejours = sejours;
        this.placements = placements;
        this.utilisateurs = utilisateurs;
        this.papier = papier;
    }

    @Transactional(readOnly = true)
    public byte[] pdf(Long id) {
        Sejour s = sejours.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Séjour introuvable."));
        if (s.enCours()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Le compte rendu s’imprime une fois la sortie enregistrée.");
        Utilisateur medecin = s.getMedecinId() == null ? null : utilisateurs.findById(s.getMedecinId()).orElse(null);
        long nuits = Math.max(1, HospitalisationService.nuits(s.getEntreeLe(), s.getSortieLe()));
        Map<String, String> lignes = new LinkedHashMap<>();
        lignes.put("Hospitalisé(e)", "du " + jour(s.getEntreeLe()) + " au " + jour(s.getSortieLe()) + " (" + nuits + (nuits > 1 ? " nuits)" : " nuit)"));
        lignes.put("Service", placements.duSejour(id).stream().map(p -> p.getLit().getChambre().getUnite().getNom()).distinct()
                .reduce((a, b) -> a + ", puis " + b).orElse(null));
        lignes.put("Médecin référent", s.getMedecinReferent());
        lignes.put("Motif d’admission", s.getMotif());
        lignes.put("Mode de sortie", s.getModeSortie() == null ? null : switch (s.getModeSortie()) {
            case DOMICILE -> "Retour à domicile";
            case TRANSFERT_EXTERNE -> "Transfert vers un autre établissement";
            case CONTRE_AVIS_MEDICAL -> "Sortie contre avis médical";
            case DECES -> "Décès";
        });
        return papier.imprimer(new PapierEntete.Page("Compte rendu d’hospitalisation", "Séjour nº " + s.getNumero(), s.getSortieLe().atZone(HospitalisationService.ZONE).toLocalDate(),
                s.getPatient(), lignes, s.getResumeSortie(), medecin, s.getMedecinReferent(), null));
    }

    private static String jour(Instant instant) { return PapierEntete.JOUR.format(instant.atZone(HospitalisationService.ZONE)); }
}
