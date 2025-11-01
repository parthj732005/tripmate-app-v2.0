# backend/db_module.py

import sqlite3

DB_PATH = 'database/tripmate.db'

def init_db():
    """Create search_logs table if not exists."""
    conn = sqlite3.connect(DB_PATH)
    cursor = conn.cursor()
    cursor.execute('''
        CREATE TABLE IF NOT EXISTS search_logs (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            city TEXT NOT NULL,
            timestamp DATETIME DEFAULT CURRENT_TIMESTAMP
        )
    ''')
    conn.commit()
    conn.close()

def log_search(city):
    """Insert a search log. Normalizes city name to title case."""
    # Normalize to title case for consistent storage
    normalized_city = city.strip().title()
    conn = sqlite3.connect(DB_PATH)
    cursor = conn.cursor()
    cursor.execute('INSERT INTO search_logs (city) VALUES (?)', (normalized_city,))
    conn.commit()
    conn.close()

def get_search_statistics():
    """Return most searched places as (city, count). Groups case-insensitively."""
    conn = sqlite3.connect(DB_PATH)
    cursor = conn.cursor()
    # Group by uppercase city name to handle case-insensitive grouping
    # Then get the most recent case variant for display
    cursor.execute('''
        WITH city_counts AS (
            SELECT UPPER(city) as city_upper, COUNT(*) as count
            FROM search_logs
            GROUP BY UPPER(city)
        ),
        city_display AS (
            SELECT UPPER(city) as city_upper, city, MAX(timestamp) as last_seen
            FROM search_logs
            GROUP BY UPPER(city)
        )
        SELECT cd.city, cc.count
        FROM city_counts cc
        JOIN city_display cd ON cc.city_upper = cd.city_upper
        ORDER BY cc.count DESC
        LIMIT 10
    ''')
    result = cursor.fetchall()
    conn.close()
    return result
