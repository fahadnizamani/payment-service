CREATE UNIQUE INDEX ux_payments_one_unresolved
    ON payments (order_id)
    WHERE status IN ('INITIATED', 'PROCESSING', 'UNKNOWN');

CREATE UNIQUE INDEX ux_payments_one_success
    ON payments (order_id)
    WHERE status = 'SUCCESS';

