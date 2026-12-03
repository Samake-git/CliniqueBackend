package Gestion.Clinique.Samake.Dossier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AntecedentRepository extends JpaRepository<Antecedent, Long> {
    List<Antecedent> findByPatient_IdOrderByActifDescIdDesc(Long patientId);
    Optional<Antecedent> findByIdAndPatient_Id(Long id, Long patientId);
}
