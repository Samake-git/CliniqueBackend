package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.Session;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Conversations en cours, en mémoire, bornées en nombre et en durée : au plus {@code max} sessions de quelques Ko,
 * soit moins de 10 Mo dans le pire des cas. Clé = structure + utilisateur : une session n'est jamais partagée
 * entre deux comptes ni deux structures. Un redémarrage du serveur les efface (aucune action n'est alors perdue :
 * rien n'est exécuté sans confirmation).
 */
@Component
public class SessionsAssistant {
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final Object[] verrous = new Object[256];
    private final Duration duree;
    private final int max;
    private final Clock horloge;

    @org.springframework.beans.factory.annotation.Autowired
    public SessionsAssistant(@Value("${keneyaso.assistant.session-minutes:${KENEYASO_ASSISTANT_SESSION_MINUTES:10}}") int minutes,
                             @Value("${keneyaso.assistant.sessions-max:${KENEYASO_ASSISTANT_SESSIONS_MAX:2000}}") int max) {
        this(Duration.ofMinutes(minutes), max, Clock.systemUTC());
    }

    SessionsAssistant(Duration duree, int max, Clock horloge) {
        if (duree.isNegative() || duree.isZero() || max < 1) throw new IllegalArgumentException("Paramètres de session invalides");
        this.duree = duree;
        this.max = max;
        this.horloge = horloge;
        Arrays.setAll(verrous, i -> new Object());
    }

    /** Sérialise les échanges d'un compte, y compris la création et la fin d'une conversation. */
    public <T> T traiter(String cle, Supplier<T> echange) {
        synchronized (verrous[Math.floorMod(cle.hashCode(), verrous.length)]) {
            return echange.get();
        }
    }

    public Session obtenir(String cle) { return sessions.get(cle); }

    public synchronized Session creer(String cle, Intention intention) {
        purger();
        if (!sessions.containsKey(cle) && sessions.size() >= max) {
            sessions.values().stream().min(Comparator.comparing(s -> s.expireLe)).ifPresent(s -> sessions.remove(s.cle, s));
        }
        Session session = new Session(cle, intention, maintenant().plus(duree));
        sessions.put(cle, session);
        return session;
    }

    /** Prolonge une session active à chaque échange. */
    public boolean prolonger(Session s) {
        return sessions.computeIfPresent(s.cle, (cle, courante) -> {
            if (courante != s) return courante;
            Instant t = maintenant();
            if (s.expiree(t)) return null;
            s.expireLe = t.plus(duree);
            return s;
        }) == s;
    }

    /** Retire la session qui a émis la confirmation, seulement si elle est encore active. */
    public boolean consommer(Session s) {
        return !s.expiree(maintenant()) && sessions.remove(s.cle, s);
    }

    public void retirer(Session s) { if (s != null) sessions.remove(s.cle, s); }

    public void purger() {
        Instant t = maintenant();
        sessions.values().removeIf(s -> s.expiree(t));
    }

    public int taille() { return sessions.size(); }

    Instant maintenant() { return horloge.instant(); }
}
