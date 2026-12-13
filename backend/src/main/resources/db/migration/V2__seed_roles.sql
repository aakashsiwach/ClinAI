INSERT INTO roles (name, description) VALUES
('ADMIN','Platform administrator'),('DATA_MANAGER','Manages clinical study data and queries'),
('INVESTIGATOR','Reviews and submits assigned site data'),('REVIEWER','Read-only clinical data reviewer')
ON CONFLICT (name) DO NOTHING;