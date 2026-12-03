package Gestion.Clinique.Samake.Dossier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DiagnosticRepository extends JpaRepository<Diagnostic, Long> {
    List<Diagnostic> findByPatient_IdOrderByDateDiagnosticDescIdDesc(Long patientId);
    Optional<Diagnostic> findByIdAndPatient_Id(Long id, Long patientId);
}
