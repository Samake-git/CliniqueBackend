package Gestion.Clinique.Samake.Dossier;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface CompteurDossierRepository extends JpaRepository<CompteurDossier, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CompteurDossier> findByAnnee(int annee);
}
