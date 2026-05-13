package com.rikkei.ss14;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.hibernate.Session;

public class ReservationCleanupJob {
    private final ReservationService reservationService;
    private final ScheduledExecutorService executorService = Executors.newSingleThreadScheduledExecutor();

    public ReservationCleanupJob(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    public void start() {
        executorService.scheduleAtFixedRate(this::releaseExpiredReservations, 1, 1, TimeUnit.MINUTES);
    }

    public void stop() {
        executorService.shutdown();
    }

    public void releaseExpiredReservations() {
        List<Long> expiredIds;

        try (Session session = HibernateUtils.getSessionFactory().openSession()) {
            expiredIds = session.createQuery(
                            """
                            select r.id
                            from CartReservation r
                            where r.status = :status
                              and r.expiresAt <= :now
                            """,
                            Long.class
                    )
                    .setParameter("status", ReservationStatus.PENDING)
                    .setParameter("now", LocalDateTime.now())
                    .setMaxResults(100)
                    .list();
        }

        for (Long reservationId : expiredIds) {
            reservationService.releaseExpiredReservation(reservationId);
        }
    }
}
