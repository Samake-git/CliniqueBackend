package Gestion.Clinique.Samake.Service;


import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;


import java.util.Date;
import java.util.List;
import java.util.Optional;

@Service
public class AnalyseService {

    @Autowired
    private AnalyseRepository analyseRepository;


    @Autowired
    private UtilisateurRepository utilisateurRepository;

    @Autowired
    private CategorieAnalyseRepository categorieAnalyseRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private TypeAnalyseRepository typeAnalyseRepository;

    @Autowired
    private AideLaboratoire aideLaboratoire;

    private Utilisateur getUtilisateurConnecte() throws Exception {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return utilisateurRepository.findByEmail(username)
                .orElseThrow(() -> new Exception("Utilisateur non trouvé"));
    }

    // Créer une nouvelle analyse
    public Analyse createAnalyse(Analyse analyse) throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();

        // Vérifier si le patient existe
        Optional<Patient> patientOpt = patientRepository.findById(analyse.getPatient().getId());
        if (!patientOpt.isPresent()) {
            throw new IllegalArgumentException("Patient introuvable avec l'ID: " + analyse.getPatient().getId());
        }

        // Vérifier si la catégorie d'analyse existe (facultatif, si la catégorie est définie)
        if (analyse.getCategorieAnalyse() != null) {
            Optional<CategorieAnalyse> categorieOpt = categorieAnalyseRepository.findById(analyse.getCategorieAnalyse().getId());
            if (!categorieOpt.isPresent()) {
                throw new IllegalArgumentException("Catégorie d'analyse introuvable avec l'ID: " + analyse.getCategorieAnalyse().getId());
            }
        }

        analyse.setId(0);
        analyse.setEtape(null);
        analyse.setEstPaye(false);
        analyse.setEtat("En Attente");
        analyse.setUser(utilisateur);
        analyse.setDateAnalyse(new Date());
        if (analyse.getCategorieAnalyse() == null && analyse.getTypeAnalyse() != null) {
            // Catégorie déduite de la discipline de l’examen : le laborantin n’a pas à la choisir.
            typeAnalyseRepository.findById(analyse.getTypeAnalyse().getId())
                    .ifPresent(type -> analyse.setCategorieAnalyse(aideLaboratoire.categorie(type.getDiscipline())));
        }

        // Sauvegarder l'analyse après les vérifications
        return analyseRepository.save(analyse);

    }

    // Récupérer toutes les analyses
    public List<Analyse> getAllAnalyses() {
        return analyseRepository.findByEtapeIsNull();
    }

    // Récupérer une analyse par ID
    public Optional<Analyse> getAnalyseById(int id) {
        return analyseRepository.findById(id);
    }

    // Mettre à jour une analyse existante
    @Transactional
    public Analyse updateAnalyse(int id, Analyse updatedAnalyse) {
        Optional<Analyse> existingAnalyse = analyseRepository.findForUpdateById(id);
        if (existingAnalyse.isPresent()) {
            Analyse analyse = existingAnalyse.get();
            verifierCircuitHistorique(analyse);
            analyse.setAppareilUtilise(updatedAnalyse.getAppareilUtilise());
            analyse.setDateAnalyse(updatedAnalyse.getDateAnalyse());
            analyse.setTypeAnalyse(updatedAnalyse.getTypeAnalyse());
            analyse.setPatient(updatedAnalyse.getPatient());
            analyse.setUser(updatedAnalyse.getUser());
            analyse.setCategorieAnalyse(updatedAnalyse.getCategorieAnalyse());
            return analyseRepository.save(analyse);
        } else {
            throw new RuntimeException("Analyse introuvable avec ID: " + id);
        }
    }

    // Supprimer une analyse par ID
    @Transactional
    public void deleteAnalyse(int id) {
        Analyse analyse = analyseRepository.findForUpdateById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        verifierCircuitHistorique(analyse);
        analyseRepository.delete(analyse);
    }

    public long getAnalysesEnAttente() {
        return analyseRepository.countByEtat("En Attente");
    }

    public long getAnalysesTraitees() {
        return analyseRepository.countByEtat("Traiter");
    }

    public long getTotalAnalyses() {
        return analyseRepository.count();
    }


    private void verifierCircuitHistorique(Analyse analyse) {
        if (analyse.getEtape() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Utilisez le circuit du laboratoire ou la facture de la visite.");
        }
    }


    // Statistiques sur les analyses
    public long countAnalysesByPatient(Patient patient) {
        return analyseRepository.countByPatient(patient);
    }

    // Récupérer les analyses par patient
    public List<Analyse> getAnalysesByConnectedPatient() throws Exception {
        // Récupérer l'utilisateur connecté
        Utilisateur utilisateur = getUtilisateurConnecte();

        // Vérifier si l'utilisateur est un patient
        if (!(utilisateur instanceof Patient)) {
            throw new Exception("L'utilisateur connecté n'est pas un patient.");
        }

        // Récupérer le patient
        Patient patient = (Patient) utilisateur;

        // Récupérer les analyses associées au patient
        return analyseRepository.findByPatient(patient);
    }


}
