package com.sns.backend.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 트랜잭션 커밋 이후에 실행할 작업을 등록하는 유틸 */
public final class TxUtils {
    private TxUtils() {}

    /** 트랜잭션이 활성화되어 있으면 커밋 후 실행, 아니면 즉시 실행 */
    public static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { r.run(); }
            });
        } else {
            r.run();
        }
    }
}
