package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.CategorieAnalyse;
import Gestion.Clinique.Samake.Repository.CategorieAnalyseRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class CategorieAnalyseService {

    @Autowired
    private CategorieAnalyseRepository categorieAnalyseRepository;

    // Add a new CategorieAnalyse
    public CategorieAnalyse addCategorieAnalyse(CategorieAnalyse categorieAnalyse) {
        categorieAnalyse.setId(0);
        categorieAnalyse.setNom(NomObligatoire.verifier(categorieAnalyse.getNom(), "de la catégorie"));
        return categorieAnalyseRepository.save(categorieAnalyse);
    }

    // Get all CategorieAnalyse
    public List<CategorieAnalyse> getAllCategories() {
        return categorieAnalyseRepository.findAll();
    }

    // Get a CategorieAnalyse by ID
    public Optional<CategorieAnalyse> getCategorieAnalyseById(int id) {
        return categorieAnalyseRepository.findById(id);
    }

    // Update an existing CategorieAnalyse
    public CategorieAnalyse updateCategorieAnalyse(int id, CategorieAnalyse updatedCategorie) throws Exception {
        Optional<CategorieAnalyse> existingCategorie = categorieAnalyseRepository.findById(id);
        if (existingCategorie.isPresent()) {
            CategorieAnalyse categorie = existingCategorie.get();
            categorie.setNom(NomObligatoire.verifier(updatedCategorie.getNom(), "de la catégorie"));
            // Set other fields as necessary
            return categorieAnalyseRepository.save(categorie);
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Catégorie introuvable.");
        }
    }

    // Delete a CategorieAnalyse by ID
    public void deleteCategorieAnalyse(int id) throws Exception {
        Optional<CategorieAnalyse> existingCategorie = categorieAnalyseRepository.findById(id);
        if (existingCategorie.isPresent()) {
            categorieAnalyseRepository.deleteById(id);
        } else {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Catégorie introuvable.");
        }
    }
}
