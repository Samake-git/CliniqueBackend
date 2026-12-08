package Gestion.Clinique.Samake.QualiteLabo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MesureControleRepository extends JpaRepository<MesureControle, Long> {
    Optional<MesureControle> findFirstByMateriel_IdOrderByMesureLeDescIdDesc(Long materiel);
    List<MesureControle> findTop9ByMateriel_IdAndStatutNotOrderByMesureLeDescIdDesc(Long materiel, MesureControle.Statut exclu);
    List<MesureControle> findByMateriel_IdAndMesureLeAfterOrderByMesureLeAscIdAsc(Long materiel, Instant depuis);
    boolean existsByMateriel_Id(Long materiel);
}
