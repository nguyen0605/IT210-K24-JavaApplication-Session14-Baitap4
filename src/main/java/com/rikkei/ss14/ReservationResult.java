package com.rikkei.ss14;

public enum ReservationResult {
    RESERVED("Giu hang thanh cong."),
    PAID("Thanh toan thanh cong."),
    OUT_OF_STOCK("Khong du hang."),
    EXPIRED("Gio hang tam da het han."),
    BUSY("He thong dang ban, vui long thu lai sau."),
    FAILED("Khong the xu ly yeu cau.");

    private final String message;

    ReservationResult(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }
}
