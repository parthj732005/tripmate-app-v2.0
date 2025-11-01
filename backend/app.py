from flask import Flask, request, jsonify
from flask_cors import CORS
from weather_module import get_weather
from seasons_module import get_season_info
from gallery_module import get_images
from chatbot_module import get_response
from db_module import init_db, log_search, get_search_statistics
import logging
import traceback
#enables flask so that JavaFX can communicate with backend through HTTP
app = Flask(__name__)
CORS(app)

# used to log everything that happens inside the backend prints it in the terminal and in the log file
logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s - %(levelname)s - %(message)s',
    handlers=[logging.FileHandler('tripmate.log'), logging.StreamHandler()]
)
logger = logging.getLogger(__name__)

init_db()

@app.route('/search_place', methods=['GET'])
def search_place():
    city = request.args.get('city', '').strip()
    if not city:
        return jsonify({"success": False, "error": "City parameter is required"}), 400

    logger.info(f"Processing search for {city}")

    try:
        log_search(city)
        logger.info(f"Logged search for {city}")
    except Exception as e:
        logger.error(f"Failed to log search for {city}: {e}")

    try:
        weather = get_weather(city)
        temp_min = weather["temp_min"]
        temp_max = weather["temp_max"]
        description = weather["description"]
        season_info = get_season_info(city, weather.get("lat"))
        images = get_images(city)
        intro = get_response(f"Give me a very short tourism intro for {city} in 1-2 sentences")
        return jsonify({
            "success": True,
            "city": city,
            "intro": intro,
            "weather": {
                "temp_min": temp_min,
                "temp_max": temp_max,
                "description": description
            },
            "seasons": season_info,
            "images": images,
            "top_places": []  
        })

    except Exception as e:
        logger.error("Search error for %s: %s", city, traceback.format_exc())
        return jsonify({"success": False, "error": str(e)}), 500

@app.route('/search_statistics', methods=['GET'])
def search_statistics():
    try:
        data = get_search_statistics()
        stats = [{"city": city, "count": count} for city, count in data]
        return jsonify({"success": True, "data": stats})
    except Exception as e:
        logger.error(traceback.format_exc())
        return jsonify({"success": False, "error": "Failed to get statistics"}), 500

@app.route('/chatbot', methods=['GET'])
def chatbot():
    query = request.args.get('query', '')
    if not query:
        return jsonify({"reply": "Please ask something."})
    try:
        reply = get_response(query)
        return jsonify({"reply": reply})
    except Exception as e:
        logger.error(traceback.format_exc())
        return jsonify({"reply": "Sorry, something went wrong with the chatbot."})

if __name__ == '__main__':
    app.run(debug=True, host='0.0.0.0', port=5000)