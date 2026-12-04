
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