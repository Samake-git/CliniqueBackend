package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.HorsLigne.BaseArretee;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;

import static org.junit.jupiter.api.Assertions.*;

/** La base s'arrête pendant le travail : le poste doit garder la saisie et la renvoyer (504), pas afficher une erreur du logiciel. */
class BaseArreteeTest {
    private static int statut(Exception panne) throws Exception {
        var reponse = new MockHttpServletResponse();
        new BaseArretee().doFilter(new MockHttpServletRequest("POST", "/api/receptionniste/ticket/rapide"), reponse, (a, b) -> {
            if (panne instanceof ServletException s) throw s;
            throw (RuntimeException) panne;
        });
        return reponse.getStatus();
    }

    @Test
    void uneBaseInjoignableVautUnServeurArrete() throws Exception {
        assertEquals(504, statut(new CannotCreateTransactionException("x", new SQLTransientConnectionException("Connection is not available"))));
        assertEquals(504, statut(new ServletException(new DataAccessResourceFailureException("x", new SQLException("An I/O error occurred", "08006")))));
        assertEquals(504, statut(new RuntimeException(new SQLException("the database system is starting up", "57P03"))));
        assertEquals(504, statut(new JpaSystemException(new RuntimeException("Unable to rollback", new SQLException("Connection is closed")))));
    }

    @Test
    void uneAutrePanneResteUnePanne() {
        assertThrows(IllegalStateException.class, () -> statut(new IllegalStateException("défaut du logiciel")));
        assertThrows(RuntimeException.class, () -> statut(new RuntimeException(new SQLException("duplicate key", "23505"))));
    }
}
