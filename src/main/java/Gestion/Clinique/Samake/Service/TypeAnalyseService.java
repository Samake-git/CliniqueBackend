package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Repository.TypeAnalyseRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class TypeAnalyseService {

    @Autowired
    private TypeAnalyseRepository typeAnalyseRepository;
    @Autowired
    private AideLaboratoire aide;

    // Créer un nouveau TypeAnalyse
    public TypeAnalyse createTypeAnalyse(TypeAnalyse typeAnalyse) {
        typeAnalyse.setId(0);
        typeAnalyse.setNom(NomObligatoire.verifier(typeAnalyse.getNom(), "de l’analyse"));
        verifierPrix(typeAnalyse);
        typeAnalyse.setDiscipline(texte(typeAnalyse.getDiscipline(), 60));
        typeAnalyse.setEchantillon(texte(typeAnalyse.getEchantillon(), 120));
        aide.categorie(typeAnalyse.getDiscipline());
        return typeAnalyseRepository.save(typeAnalyse);
    }

    // Récupérer tous les types d'analyse
    public List<TypeAnalyse> getAllTypeAnalyses() {
        return typeAnalyseRepository.findAll();
    }

    // Récupérer un type d'analyse par ID
    public Optional<TypeAnalyse> getTypeAnalyseById(int id) {
        return typeAnalyseRepository.findById(id);
    }

    // Mettre à jour un type d'analyse
    public TypeAnalyse updateTypeAnalyse(int id, TypeAnalyse updatedTypeAnalyse) {
        Optional<TypeAnalyse> existingTypeAnalyse = typeAnalyseRepository.findById(id);
        if (existingTypeAnalyse.isPresent()) {
            TypeAnalyse typeAnalyse = existingTypeAnalyse.get();
            typeAnalyse.setNom(NomObligatoire.verifier(updatedTypeAnalyse.getNom(), "de l’analyse"));
            verifierPrix(updatedTypeAnalyse);
            typeAnalyse.setPrix(updatedTypeAnalyse.getPrix());
            // Discipline et échantillon : seulement s’ils sont envoyés (l’ancien formulaire ne les connaît pas).
            if (updatedTypeAnalyse.getDiscipline() != null) {
                typeAnalyse.setDiscipline(texte(updatedTypeAnalyse.getDiscipline(), 60));
                aide.categorie(typeAnalyse.getDiscipline());
            }
            if (updatedTypeAnalyse.getEchantillon() != null) typeAnalyse.setEchantillon(texte(updatedTypeAnalyse.getEchantillon(), 120));
            return typeAnalyseRepository.save(typeAnalyse);
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Type d’analyse introuvable.");
        }
    }

    private static void verifierPrix(TypeAnalyse type) {
        if (type.getPrix() < 0 || type.getPrix() != type.getPrix())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Le tarif ne peut pas être négatif.");
    }

    private static String texte(String valeur, int limite) {
        if (valeur == null || valeur.isBlank()) return null;
        String texte = valeur.strip();
        return texte.length() > limite ? texte.substring(0, limite) : texte;
    }

    // Supprimer un type d'analyse par ID
    public void deleteTypeAnalyse(int id) {
        typeAnalyseRepository.deleteById(id);
    }
}
