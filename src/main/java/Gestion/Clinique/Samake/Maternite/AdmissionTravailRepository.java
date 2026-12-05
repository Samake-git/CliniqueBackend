package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AdmissionTravailRepository extends JpaRepository<AdmissionTravail, Long> {
    Optional<AdmissionTravail> findByGrossesse_Id(Long grossesse);
}
