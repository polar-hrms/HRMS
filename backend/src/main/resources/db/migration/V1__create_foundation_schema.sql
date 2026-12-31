-- V1__create_foundation_schema.sql
-- Phase 1 creates the module schemas only. No HR business tables are created.
-- PostgreSQL folds unquoted identifiers to lowercase, so the logical schema
-- names POLAR_<MODULE> are stored as polar_<module>.

CREATE SCHEMA IF NOT EXISTS polar_sys;
CREATE SCHEMA IF NOT EXISTS polar_tenant;
CREATE SCHEMA IF NOT EXISTS polar_auth;
CREATE SCHEMA IF NOT EXISTS polar_iam;
CREATE SCHEMA IF NOT EXISTS polar_org;
CREATE SCHEMA IF NOT EXISTS polar_emp;
CREATE SCHEMA IF NOT EXISTS polar_att;
CREATE SCHEMA IF NOT EXISTS polar_lev;
CREATE SCHEMA IF NOT EXISTS polar_shift;
CREATE SCHEMA IF NOT EXISTS polar_audit;
CREATE SCHEMA IF NOT EXISTS polar_notif;
