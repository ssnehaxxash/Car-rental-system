# Car Rental System

A Java-based backend application that automates car rental workflows, including customer registration, booking, availability checks, billing, and returns, backed by a local database and HTTP request handlers.

## Overview

The system exposes server-side handlers through `CarRentalServer.java` to manage fleet queries, rentals, returns, and static assets while persisting data in `car_rental.db`.

## Features

- **Customer Registration & Records:** Digitizes customer and rental records for centralized tracking[cite: 1].
- **Availability Checks & Booking:** Handles vehicle availability checks and rental reservations[cite: 1].
- **Billing & Returns:** Processes rental billing and vehicle return workflows[cite: 1].
- **HTTP Handlers:** Includes dedicated handler classes for cars, rentals, returns, and static content[cite: 1].

## Repository Structure

```text
Car-rental-system/
├── CarRentalServer.java
├── CarRentalServer.class
├── CarRentalServer$CarsHandler.class
├── CarRentalServer$RentHandler.class
├── CarRentalServer$ReturnHandler.class
├── CarRentalServer$StaticHandler.class
└── car_rental.db
