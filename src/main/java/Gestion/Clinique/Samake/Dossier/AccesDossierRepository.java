package Gestion.Clinique.Samake.Dossier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccesDossierRepository extends JpaRepository<AccesDossier, Long> {
    List<AccesDossier> findByPatientIdOrderByProprietaireDescAjouteLeAsc(Long patientId);
    Optional<AccesDossier> findByPatientIdAndUtilisateurId(Long patientId, Long utilisateurId);
    boolean existsByPatientId(Long patientId);
}
