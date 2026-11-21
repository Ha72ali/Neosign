
CREATE TABLE app_info (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_name VARCHAR(100) NOT NULL,
    app_version VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    PRIMARY KEY (id)
);

INSERT INTO app_info (
    app_name,
    app_version,
    status
)
VALUES (
    'NeoSign',
    '0.1.0',
    'RUNNING'
);
