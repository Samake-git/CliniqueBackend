package Gestion.Clinique.Samake.Dossier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AllergieRepository extends JpaRepository<Allergie, Long> {
    List<Allergie> findByPatient_IdOrderByActiveDescIdDesc(Long patientId);
    Optional<Allergie> findByIdAndPatient_Id(Long id, Long patientId);
}
