package Gestion.Clinique.Samake.Rapport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ParametresRapportRepository extends JpaRepository<ParametresRapport, Long> {
    Optional<ParametresRapport> findFirstByOrderByIdAsc();
}
