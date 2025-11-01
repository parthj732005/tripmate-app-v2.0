import json
import traceback
import logging
from datetime import datetime, date, timedelta
from amadeus import Client, ResponseError

from langchain_openai import ChatOpenAI
from langchain_core.tools import tool
from langchain_core.messages import HumanMessage
from langgraph.prebuilt import create_react_agent

from weather_module import get_weather

# Setup logging
logger = logging.getLogger(__name__)

# ------------------- Load API Keys -------------------
with open('../config/api_keys.json', 'r') as f:
    api_config = json.load(f)

openai_key = api_config.get('openai', '')
amadeus_id = api_config.get('amadeus_client_id', '')
amadeus_secret = api_config.get('amadeus_client_secret', '')

llm = ChatOpenAI(
    model="gpt-4o-mini",
    temperature=0.5,
    api_key=openai_key
) if openai_key else None

amadeus = Client(
    client_id=amadeus_id,
    client_secret=amadeus_secret
) if (amadeus_id and amadeus_secret) else None


# ------------------- Helpers: IATA / Date / Names -------------------
def resolve_iata_dynamic(amadeus_client, city_or_airport: str) -> str:
    """
    Resolve any city or airport name to a valid IATA code via Amadeus.
    Cleans user input like 'JFK airport' or 'mumbai intl airport'.
    """
    if not city_or_airport:
        return ""

    text = city_or_airport.strip().upper().replace("AIRPORT", "").replace("INTL", "").strip()

    # If already 3 letters
    if len(text) == 3 and text.isalpha():
        return text

    try:
        resp = amadeus_client.reference_data.locations.get(
            keyword=text,
            subType="CITY,AIRPORT"
        )
        data = getattr(resp, "data", [])
        if not data:
            return text[:3].upper()

        # Prefer CITY, else AIRPORT
        for item in data:
            if item.get("iataCode"):
                return item["iataCode"]
        return text[:3].upper()
    except Exception as e:
        logger.error(f"IATA lookup failed for {text}: {e}")
        return text[:3].upper()

def validate_and_format_date(date_str: str) -> str:
    """Parse common formats and ensure date is future but within ~330 days."""
    s = (date_str or "").strip()
    dt = None
    for fmt in ("%d %B %Y", "%d %b %Y", "%Y-%m-%d"):
        try:
            dt = datetime.strptime(s, fmt)
            break
        except ValueError:
            pass
    if not dt:
        raise ValueError(f"Date format not recognised: {date_str}")

    dep_date = dt.date()
    today = date.today()
    if dep_date <= today:
        raise ValueError(f"Date {dep_date} must be in the future.")
    if dep_date > today + timedelta(days=330):
        raise ValueError(f"Date {dep_date} is too far in future for flight search (limit ≈ 11 months).")
    return dep_date.isoformat()


def get_airline_name(code: str):
    try:
        resp = amadeus.reference_data.airlines.get(airlineCodes=code)
        if resp.data and "businessName" in resp.data[0]:
            return resp.data[0]["businessName"]
        return code
    except Exception:
        return code


def get_airport_name(iata_code: str):
    try:
        resp = amadeus.reference_data.locations.get(
            keyword=iata_code,
            subType="AIRPORT"
        )
        if resp.data:
            loc = resp.data[0]
            city = loc.get("address", {}).get("cityName", "")
            name = loc.get("name", "")
            return f"{name}, {city}" if name else iata_code
        return iata_code
    except Exception:
        return iata_code


# ------------------- Flight Search -------------------

def search_flights(origin: str, destination: str, date_str: str) -> str:
    if not amadeus:
        logger.error("Amadeus API not configured")
        return "⚠️ Amadeus API not configured."

    try:
        logger.info(f"Searching flights: {origin} -> {destination} on {date_str}")
        origin_code = resolve_iata_dynamic(amadeus, origin)
        destination_code = resolve_iata_dynamic(amadeus, destination)
        departure_date = validate_and_format_date(date_str)
        logger.info(f"Resolved: {origin_code} -> {destination_code} on {departure_date}")
    except ValueError as ve:
        logger.error(f"Validation error: {ve}")
        return str(ve)

    try:
        response = amadeus.shopping.flight_offers_search.get(
            originLocationCode=origin_code,
            destinationLocationCode=destination_code,
            departureDate=departure_date,
            adults=1,
            currencyCode="EUR",
            max=3
        )
        offers = response.data
        if not offers:
            return (
                f"No flights found from {origin_code} → {destination_code} on {departure_date}.\n"
                "Tip: Try a nearer date (within ~11 months) or specific airport codes."
            )

        lines = [f"✈️ Flight Options – {origin_code} → {destination_code} ({departure_date})\n"]

        for i, offer in enumerate(offers[:3], start=1):
            airline_code = offer["validatingAirlineCodes"][0]
            price = offer["price"]["total"]
            currency = offer["price"]["currency"]
            itinerary_duration = offer["itineraries"][0]["duration"]
            airline_name = get_airline_name(airline_code)

            lines.append(f"Option {i}: {airline_name} ({airline_code}) — {price} {currency}")

            segments = offer["itineraries"][0]["segments"]
            num_stops = max(0, len(segments) - 1)
            stop_text = "non-stop" if num_stops == 0 else f"{num_stops} stop{'s' if num_stops > 1 else ''}"

            lines.append(f"Route ({stop_text}):")
            lines.append(f"Total Duration: {itinerary_duration}")

            # 🔁 Loop through all flight segments (handles stops)
            for seg in segments:
                dep = seg["departure"]
                arr = seg["arrival"]
                dep_time = datetime.fromisoformat(dep["at"]).strftime("%I:%M %p")
                arr_time = datetime.fromisoformat(arr["at"]).strftime("%I:%M %p")
                dep_full = get_airport_name(dep["iataCode"])
                arr_full = get_airport_name(arr["iataCode"])

                lines.append(
                    f"  • {dep_full} ({dep['iataCode']}) → {arr_full} ({arr['iataCode']}) "
                    f"[{dep_time} → {arr_time}]"
                )

            lines.append("---")


        return "\n".join(lines)

    except ResponseError as e:
        logger.error(f"Amadeus API error: {e}")
        if hasattr(e, "response") and hasattr(e.response, "result"):
            detail = e.response.result.get("errors", [{}])[0].get("detail", str(e))
            return f"⚠️ Flight search failed: {detail}"
        return f"⚠️ Flight search failed: {str(e)}"

    except Exception as e:
        traceback.print_exc()
        return f"Error fetching flights: {str(e)}"


# ------------------- Tools -------------------

@tool
def search_flights_tool(text: str) -> str:
    """Find flights between two cities for a given date."""
    try:
        extraction_prompt = f"""
Extract flight details from this user request and return valid JSON only:
{{
  "origin": "",
  "destination": "",
  "date": ""
}}

User query: "{text}"
"""
        details = llm.invoke([HumanMessage(content=extraction_prompt)]).content
        start, end = details.find('{'), details.rfind('}') + 1
        data = json.loads(details[start:end])
        origin, destination, date_str = data["origin"], data["destination"], data["date"]
        if not (origin and destination and date_str):
            return "Please mention valid origin, destination, and date."
        return search_flights(origin, destination, date_str)
    except Exception as e:
        traceback.print_exc()
        return f"Could not extract flight details: {e}"


@tool
def weather_tool(city: str) -> str:
    """Get current weather information for a city."""
    try:
        data = get_weather(city)
        if not data:
            return f"Could not fetch weather for {city}."
        desc = data["description"].capitalize()
        temp_min = data["temp_min"]
        temp_max = data["temp_max"]
        return (
            f"Weather in {city.title()}:\n"
            f"Condition: {desc}\n"
            f"Temperature: {temp_min}°C to {temp_max}°C\n"
        )
    except Exception as e:
        return f"Error getting weather: {str(e)}"


tools = [search_flights_tool, weather_tool]


# ------------------- Agent -------------------

def create_travel_agent():
    if not llm:
        return None

    # Create agent using LangGraph's create_react_agent (latest syntax)
    agent_executor = create_react_agent(
        model=llm,
        tools=tools,
        prompt="You are a helpful travel assistant that can search for flights and provide weather information. When users ask about flights, use the search_flights_tool. When they ask about weather, use the weather_tool. Always provide clear and helpful responses."
    )

    return agent_executor


travel_agent = None

def _ensure_agent():
    """Lazy initialization of travel agent"""
    global travel_agent
    if travel_agent is None and llm:
        logger.info("Initializing travel agent...")
        travel_agent = create_travel_agent()
        logger.info("Travel agent initialized successfully")
    return travel_agent


# ------------------- Public entry -------------------

def get_response(user_input: str):
    if not llm:
        logger.error("LLM not configured")
        return "LLM not configured. Please check your OpenAI API key."

    agent = _ensure_agent()
    if not agent:
        logger.error("Travel agent not initialized")
        return "Travel agent not initialized."

    try:
        logger.info(f"Processing user query: {user_input}")

        result = agent.invoke(
            {"messages": [("user", user_input)]}
        )

        logger.debug(f"Agent result type: {type(result)}")

        if isinstance(result, dict) and "messages" in result:
            msgs = result["messages"]
            if isinstance(msgs, list) and msgs:
                last_msg = msgs[-1]
                if hasattr(last_msg, "content"):
                    response = (last_msg.content or "").strip()
                    response = response.replace("**", "")
                    logger.info(f"Agent response: {response[:100]}...")
                    return response
                return str(last_msg).strip()

        logger.warning(f"Unexpected result format: {result}")
        return str(result).strip()

    except Exception as e:
        logger.error(f"Error in get_response: {str(e)}")
        traceback.print_exc()
        return f"Error: {str(e)}"
