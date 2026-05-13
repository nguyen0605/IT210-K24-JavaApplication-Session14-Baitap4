package com.rikkei.ss14;

import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import java.time.LocalDateTime;
import org.hibernate.Session;
import org.hibernate.Transaction;

public class ReservationService {
    private static final int RESERVATION_MINUTES = 15;

    public ReservationResult reserveForCheckout(Long customerId, Long productId, int quantity) {
        Transaction tx = null;

        try (Session session = HibernateUtils.getSessionFactory().openSession()) {
            tx = session.beginTransaction();

            Product product = session.find(Product.class, productId, LockModeType.PESSIMISTIC_WRITE);
            if (product == null) {
                throw new IllegalArgumentException("San pham khong ton tai!");
            }
            if (product.getStock() < quantity) {
                tx.rollback();
                return ReservationResult.OUT_OF_STOCK;
            }

            product.setStock(product.getStock() - quantity);
            CartReservation reservation = new CartReservation(
                    customerId,
                    productId,
                    quantity,
                    LocalDateTime.now().plusMinutes(RESERVATION_MINUTES)
            );
            session.persist(reservation);

            tx.commit();
            return ReservationResult.RESERVED;
        } catch (PessimisticLockException | LockTimeoutException e) {
            rollback(tx);
            System.out.println("Tranh chap khi giu hang: " + e.getMessage());
            return ReservationResult.BUSY;
        } catch (Exception e) {
            rollback(tx);
            System.out.println("Loi giu hang: " + e.getMessage());
            return ReservationResult.FAILED;
        }
    }

    public ReservationResult completePayment(Long reservationId) {
        Transaction tx = null;

        try (Session session = HibernateUtils.getSessionFactory().openSession()) {
            tx = session.beginTransaction();

            CartReservation reservation = session.find(
                    CartReservation.class,
                    reservationId,
                    LockModeType.PESSIMISTIC_WRITE
            );
            if (reservation == null || reservation.getStatus() != ReservationStatus.PENDING) {
                throw new IllegalStateException("Gio hang tam khong hop le!");
            }

            if (reservation.getExpiresAt().isBefore(LocalDateTime.now())) {
                releaseReservation(session, reservation);
                tx.commit();
                return ReservationResult.EXPIRED;
            }

            reservation.setStatus(ReservationStatus.PAID);
            tx.commit();
            return ReservationResult.PAID;
        } catch (PessimisticLockException | LockTimeoutException e) {
            rollback(tx);
            System.out.println("Tranh chap khi thanh toan: " + e.getMessage());
            return ReservationResult.BUSY;
        } catch (Exception e) {
            rollback(tx);
            System.out.println("Loi thanh toan: " + e.getMessage());
            return ReservationResult.FAILED;
        }
    }

    public void releaseExpiredReservation(Long reservationId) {
        Transaction tx = null;

        try (Session session = HibernateUtils.getSessionFactory().openSession()) {
            tx = session.beginTransaction();

            CartReservation reservation = session.find(
                    CartReservation.class,
                    reservationId,
                    LockModeType.PESSIMISTIC_WRITE
            );
            if (reservation == null || reservation.getStatus() != ReservationStatus.PENDING) {
                tx.commit();
                return;
            }

            if (!reservation.getExpiresAt().isAfter(LocalDateTime.now())) {
                releaseReservation(session, reservation);
            }

            tx.commit();
        } catch (Exception e) {
            rollback(tx);
            System.out.println("Loi hoan kho reservation " + reservationId + ": " + e.getMessage());
        }
    }

    private void releaseReservation(Session session, CartReservation reservation) {
        Product product = session.find(Product.class, reservation.getProductId(), LockModeType.PESSIMISTIC_WRITE);
        if (product == null) {
            reservation.setStatus(ReservationStatus.RELEASE_FAILED);
            return;
        }

        product.setStock(product.getStock() + reservation.getQuantity());
        reservation.setStatus(ReservationStatus.RELEASED);
    }

    private void rollback(Transaction tx) {
        if (tx != null && tx.isActive()) {
            tx.rollback();
        }
    }
}
