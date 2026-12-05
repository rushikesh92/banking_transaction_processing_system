-- dev seed: 20 customers, 100 accounts (ACC1001..ACC1100)


INSERT INTO customer (name, email, phone)
SELECT 'Customer ' || lpad(n::text, 2, '0'),
       'customer' || lpad(n::text, 2, '0') || '@example.com',
       '+9190000' || lpad(n::text, 5, '0')
FROM generate_series(1, 20) AS n
ORDER BY n;

INSERT INTO account (account_id, customer_id, balance, status)
SELECT 'ACC' || (1000 + n),
       c.customer_id,
       50000 + n * 1000,
       CASE
           WHEN n = 13               THEN 'FROZEN'
           WHEN n = 77               THEN 'CLOSED'
           WHEN n % 25 = 0           THEN 'INACTIVE'
           ELSE 'ACTIVE'
       END
FROM generate_series(1, 100) AS n
JOIN customer c ON c.email = 'customer' || lpad((((n - 1) / 5) + 1)::text, 2, '0') || '@example.com'
ORDER BY n;

-- one ADMIN.
INSERT INTO app_user (username, password_hash, role, customer_id)
VALUES ('admin', '$2a$10$KTYRd8yCTQFBHZbRsS91yO10kPS3tF2lv0XQsA51FmNTQiUak/Yk2', 'ADMIN', NULL);

-- one CUSTOMER user per customer: cust1001 owns ACC1001..ACC1005, cust1002 owns ACC1006..ACC1010, ...
INSERT INTO app_user (username, password_hash, role, customer_id)
SELECT 'cust' || (1000 + c.customer_id),
       '$2a$10$hIaFLWl0uiTgki1VKDNdIOza5BPQPuDgdwrFUy24O8MVQkhftPTfW',
       'CUSTOMER',
       c.customer_id
FROM customer c
ORDER BY c.customer_id;
