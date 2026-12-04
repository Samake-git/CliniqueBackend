package Gestion.Clinique.Samake.QualiteLabo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AppareilRepository extends JpaRepository<Appareil, Long> {
    List<Appareil> findAllByOrderByNomAsc();
    boolean existsByNomIgnoreCase(String nom);
    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);
}
