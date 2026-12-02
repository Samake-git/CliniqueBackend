package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.TypeAnalyse;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TypeAnalyseRepository extends JpaRepository<TypeAnalyse, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TypeAnalyse> findForUpdateById(Integer id);
}
