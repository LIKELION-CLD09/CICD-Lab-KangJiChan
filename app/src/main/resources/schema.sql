CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(50) NOT NULL,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    CHECK (role IN ('USER', 'ADMIN'))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS resources (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    type VARCHAR(20) NOT NULL,
    description TEXT,
    location VARCHAR(150) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    approval_required BOOLEAN NOT NULL,
    capacity INT,
    amenities TEXT,
    category VARCHAR(50),
    model_name VARCHAR(100),
    management_number VARCHAR(100) UNIQUE,
    CHECK (status IN ('AVAILABLE', 'MAINTENANCE', 'UNAVAILABLE')),
    CHECK (active IN (0, 1) AND approval_required IN (0, 1)),
    CHECK ((type = 'ROOM' AND capacity IS NOT NULL AND capacity > 0
            AND category IS NULL AND model_name IS NULL AND management_number IS NULL)
        OR (type = 'EQUIPMENT' AND capacity IS NULL AND amenities IS NULL
            AND category IS NOT NULL AND model_name IS NOT NULL AND management_number IS NOT NULL))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS resource_restrictions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    resource_id BIGINT NOT NULL,
    type VARCHAR(20) NOT NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME,
    reason TEXT NOT NULL,
    created_by BIGINT NOT NULL,
    FOREIGN KEY (resource_id) REFERENCES resources(id),
    FOREIGN KEY (created_by) REFERENCES users(id),
    CHECK (type IN ('MAINTENANCE', 'UNAVAILABLE')),
    CHECK (end_at IS NULL OR start_at < end_at),
    UNIQUE KEY uk_restrictions_resource_id (resource_id, id),
    INDEX idx_restrictions_resource_start (resource_id, start_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS reservations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME NOT NULL,
    purpose TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    status_reason TEXT,
    restriction_id BIGINT,
    usage_confirmed_at DATETIME,
    completed_at DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (resource_id) REFERENCES resources(id),
    FOREIGN KEY (resource_id, restriction_id) REFERENCES resource_restrictions(resource_id, id),
    CHECK (start_at < end_at),
    CHECK (status IN ('PENDING','CONFIRMED','REJECTED','CANCELLED','COMPLETED','NO_SHOW')),
    CHECK (status <> 'REJECTED' OR status_reason IS NOT NULL),
    CHECK (restriction_id IS NULL OR (status IN ('REJECTED','CANCELLED') AND status_reason IS NOT NULL)),
    CHECK ((status = 'COMPLETED' AND completed_at IS NOT NULL)
        OR (status <> 'COMPLETED' AND completed_at IS NULL)),
    INDEX idx_reservations_resource_start (resource_id, status, start_at),
    INDEX idx_reservations_user_start (user_id, start_at)
) ENGINE=InnoDB;
