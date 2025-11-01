@echo off
echo ================================
echo TripMate Backend Setup
echo ================================
echo.

echo Checking Python installation...
python --version
if errorlevel 1 (
    echo ERROR: Python not found! Please install Python 3.10 or higher.
    pause
    exit /b 1
)

echo.
echo Installing/Updating dependencies...
python -m pip install --upgrade pip
python -m pip install --upgrade langchain langchain-openai langchain-core
python -m pip install -r requirements.txt

echo.
echo ================================
echo Testing installation...
echo ================================
python -c "from langchain.agents import create_agent; print('✅ LangChain installed correctly')"
python -c "import flask; print('✅ Flask installed correctly')"
python -c "from langchain_openai import ChatOpenAI; print('✅ LangChain OpenAI installed correctly')"

echo.
echo ================================
echo Setup complete!
echo ================================
echo.
echo Next steps:
echo 1. Make sure your API keys are set in ../config/api_keys.json
echo 2. Run: python app.py
echo.
pause
