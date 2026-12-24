package Gestion.Clinique.Samake.Documents;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentMedicalRepository extends JpaRepository<DocumentMedical, Long> {
    List<DocumentMedical> findTop50ByPatient_IdOrderByIdDesc(Long patientId);
}
