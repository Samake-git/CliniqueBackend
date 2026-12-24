package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ResultatExamen;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.ResultatExamenRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Service
public class ResultatExamenService {

    @Autowired
    private ResultatExamenRepository resultatExamenRepository;
    @Autowired
    private AnalyseRepository analyseRepository;

    @Autowired
    private UtilisateurRepository utilisateurRepository;
    @Autowired
    private ResultatsLaboratoirePatient resultatsPatient;


    private Utilisateur getUtilisateurConnecte() throws Exception {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new Exception("Utilisateur non trouvé"));
    }

    // Créer un nouveau résultat d'examen
    @Transactional
    public ResultatExamen createResultatExamen(ResultatExamen resultatExamen) throws Exception {
        if (resultatExamen.getAnalyse() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez l’analyse concernée.");
        // Vérifier si l'analyse existe
        Optional<Analyse> analyseOpt = analyseRepository.findForUpdateById(resultatExamen.getAnalyse().getId());

        if (!analyseOpt.isPresent()) {
            // Lever une exception si l'analyse n'existe pas
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Analyse introuvable.");
        }
        verifierCircuitHistorique(analyseOpt.get());

        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();
        resultatExamen.setId(0);
        resultatExamen.setUser(utilisateur);
        resultatExamen.setDateExamen(new Date());
        analyseOpt.get().setEtat("Traiter");
        resultatExamen.setAnalyse(analyseOpt.get());

        // Si l'analyse existe, sauvegarder le résultat de l'examen
        return resultatExamenRepository.save(resultatExamen);
    }


    // Récupérer tous les résultats d'examen
    public List<ResultatExamen> getAllResultats() {
        return resultatExamenRepository.trouverResultatsHistoriques();
    }

    // Récupérer un résultat d'examen par ID
    public Optional<ResultatExamen> getResultatById(int id) {
        return resultatExamenRepository.findById(id);
    }

    // Mettre à jour un résultat d'examen existant
    public ResultatExamen updateResultatExamen(int id, ResultatExamen updatedResultat) {
        Optional<ResultatExamen> existingResultatOpt = resultatExamenRepository.findById(id);
        if (existingResultatOpt.isPresent()) {
            ResultatExamen existingResultat = existingResultatOpt.get();
            verifierCircuitHistorique(existingResultat.getAnalyse());
            Analyse destination = updatedResultat.getAnalyse() == null ? null : analyseRepository.findById(updatedResultat.getAnalyse().getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            verifierCircuitHistorique(destination);
            existingResultat.setDateExamen(updatedResultat.getDateExamen());
            existingResultat.setNomExamen(updatedResultat.getNomExamen());
            existingResultat.setResultat(updatedResultat.getResultat());
            existingResultat.setUnite(updatedResultat.getUnite());
            existingResultat.setNorme(updatedResultat.getNorme());
            existingResultat.setCommentaire(updatedResultat.getCommentaire());
            existingResultat.setAnalyse(destination);
            return resultatExamenRepository.save(existingResultat);
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Résultat introuvable.");
        }
    }


    // Supprimer un résultat d'examen par ID
    public void deleteResultatExamen(int id) {
        resultatExamenRepository.findById(id).ifPresent(resultat -> {
            verifierCircuitHistorique(resultat.getAnalyse());
            resultatExamenRepository.delete(resultat);
        });
    }

    private void verifierCircuitHistorique(Analyse analyse) {
        if (analyse != null && analyse.getEtape() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce résultat appartient au circuit du laboratoire.");
        }
    }

    // Récupérer les résultats d'examen pour le patient connecté
    @Transactional(readOnly = true)
    public List<ResultatExamen> getResultatsByConnectedPatient() throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();

        // Vérifier si l'utilisateur est un patient
        if (!(utilisateur instanceof Patient)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Réservé au patient connecté.");
        }

        // Récupérer le patient
        Patient patient = (Patient) utilisateur;

        // Un résultat du circuit laboratoire n'apparaît au patient qu'une fois l'analyse réglée à la caisse.
        return resultatExamenRepository.trouverResultatsPourPatient(patient.getId()).stream()
                .filter(r -> r.getAnalyse() == null || r.getAnalyse().getEtape() == null || resultatsPatient.regle(r.getAnalyse()))
                .toList();
    }
}
