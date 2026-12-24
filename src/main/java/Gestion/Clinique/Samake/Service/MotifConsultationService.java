package Gestion.Clinique.Samake.Service;



import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;


@Service
public class MotifConsultationService {

    @Autowired
    private MotifConsultationRepository motifConsultationRepository;

    @Autowired
    private Gestion.Clinique.Samake.Repository.TicketRepository tickets;

    public MotifConsultation ajouterMotifConsultation(MotifConsultation motif) {
        motif.setId(0);
        verifier(motif, null);
        return motifConsultationRepository.save(motif);
    }

    /** Nom obligatoire et unique dans la structure (casse et espaces ignorés), tarif positif ou nul. */
    private void verifier(MotifConsultation motif, Integer idModifie) {
        String nom = motif.getNom() == null ? "" : motif.getNom().trim().replaceAll("\\s+", " ");
        if (nom.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez le nom du motif.");
        if (nom.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le nom du motif est trop long (120 caractères au plus).");
        if (motif.getPrix() < 0 || Float.isNaN(motif.getPrix())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le tarif ne peut pas être négatif.");
        // Deux motifs anciens peuvent déjà porter le même nom : on doit pouvoir changer leur tarif sans changer le nom.
        boolean memeNom = idModifie != null && motifConsultationRepository.findById(idModifie)
                .map(m -> m.getNom() != null && m.getNom().trim().replaceAll("\\s+", " ").equalsIgnoreCase(nom)).orElse(false);
        boolean doublon = !memeNom && motifConsultationRepository.findAll().stream()
                .anyMatch(m -> (idModifie == null || m.getId() != idModifie) && m.getNom() != null
                        && m.getNom().trim().replaceAll("\\s+", " ").equalsIgnoreCase(nom));
        if (doublon) throw new ResponseStatusException(HttpStatus.CONFLICT, "Le motif « " + nom + " » existe déjà.");
        motif.setNom(nom);
    }

    public MotifConsultation modifierMotifConsultation(int id, MotifConsultation updatedMotif) {
        MotifConsultation motif = motifConsultationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Motif introuvable."));
        verifier(updatedMotif, id);
        motif.setNom(updatedMotif.getNom());
        motif.setDescription(updatedMotif.getDescription());
        motif.setPrix(updatedMotif.getPrix());
        return motifConsultationRepository.save(motif);
    }

    // Supprimer un motif de consultation par ID
    public void deleteMotif(int id) throws Exception {
        MotifConsultation motif = motifConsultationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Motif introuvable."));
        if (tickets.existsByMotifConsultation_Id(id))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce motif a déjà servi pour des tickets : modifiez-le plutôt que de le supprimer.");
        motifConsultationRepository.delete(motif);
    }

    // Méthode pour récupérer tous les motifs
    public List<MotifConsultation> getAllMotifs() {
        return motifConsultationRepository.findAll();
    }

    // Méthode pour récupérer un motif par ID
    public MotifConsultation getMotifById(int id) throws Exception {
        return motifConsultationRepository.findById(id)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Motif introuvable."));
    }

}
