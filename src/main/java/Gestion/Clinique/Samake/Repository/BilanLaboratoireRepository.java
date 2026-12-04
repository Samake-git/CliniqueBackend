package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.BilanLaboratoire;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BilanLaboratoireRepository extends JpaRepository<BilanLaboratoire, Long> {
    List<BilanLaboratoire> findAllByOrderByNomAsc();
    boolean existsByNomIgnoreCase(String nom);
}
