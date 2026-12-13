/**
 * MorgenBriefing - Google Apps Script Email Automation
 *
 * Automatically sends a styled HTML morning briefing email to your Gmail account
 * containing today's weather forecast (from Open-Meteo) and your Google Calendar agenda.
 *
 * Setup Instructions:
 * 1. Open https://script.google.com and click "New Project"
 * 2. Replace Code.gs with this code.
 * 3. Update LAT, LON, and LOCATION_NAME below if needed.
 * 4. Run `setupDailyTrigger()` once to schedule an automated daily email every morning at 7:00 AM.
 */

// Configuration
const LAT = 49.0069;
const LON = 8.4037;
const LOCATION_NAME = "Karlsruhe";

/**
 * Main function to generate and send the morning briefing email.
 */
function sendMorningBriefing() {
  const userEmail = Session.getActiveUser().getEmail();
  const today = new Date();

  const weather = fetchWeatherData(LAT, LON);
  const events = fetchCalendarEvents(today);
  const htmlBody = buildHtmlEmail(today, weather, events);

  const dateFormatted = Utilities.formatDate(today, Session.getScriptTimeZone(), "EEEE, d. MMMM yyyy");
  const subject = `🌅 MorgenBriefing - ${dateFormatted}`;

  MailApp.sendEmail({
    to: userEmail,
    subject: subject,
    htmlBody: htmlBody
  });

  Logger.log("MorgenBriefing email successfully sent to: " + userEmail);
}

/**
 * Fetches current weather & daily forecast from Open-Meteo API.
 */
function fetchWeatherData(lat, lon) {
  try {
    const url = `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1`;
    const response = UrlFetchApp.fetch(url);
    const json = JSON.parse(response.getContentText());

    return {
      temp: Math.round(json.current.temperature_2m),
      code: json.current.weather_code,
      maxTemp: Math.round(json.daily.temperature_2m_max[0]),
      minTemp: Math.round(json.daily.temperature_2m_min[0]),
      rainProb: json.daily.precipitation_probability_max[0] || 0,
      conditionText: getWeatherConditionText(json.current.weather_code)
    };
  } catch (error) {
    Logger.log("Error fetching weather: " + error);
    return null;
  }
}

/**
 * Fetches today's events from the default Google Calendar.
 */
function fetchCalendarEvents(date) {
  try {
    const calendar = CalendarApp.getDefaultCalendar();
    const events = calendar.getEventsForDay(date);

    return events.map(event => {
      return {
        title: event.getTitle() || "(ohne Titel)",
        isAllDay: event.isAllDayEvent(),
        startTime: event.isAllDayEvent() ? "Ganztägig" : Utilities.formatDate(event.getStartTime(), Session.getScriptTimeZone(), "HH:mm"),
        endTime: event.isAllDayEvent() ? "" : Utilities.formatDate(event.getEndTime(), Session.getScriptTimeZone(), "HH:mm"),
        location: event.getLocation() || ""
      };
    });
  } catch (error) {
    Logger.log("Error fetching calendar events: " + error);
    return [];
  }
}

/**
 * Maps Open-Meteo weather codes to German text strings.
 */
function getWeatherConditionText(code) {
  const codes = {
    0: "Klar", 1: "Überwiegend klar", 2: "Teils bewölkt", 3: "Bedeckt",
    45: "Nebel", 48: "Nebel", 51: "Nieselregen", 53: "Nieselregen", 55: "Nieselregen",
    61: "Regen", 63: "Regen", 65: "Starker Regen", 71: "Schnee", 73: "Schnee",
    80: "Regenschauer", 81: "Starker Regenschauer", 95: "Gewitter"
  };
  return codes[code] || "Unbekannt";
}

/**
 * Builds a modern HTML email layout with inline CSS styles.
 */
function buildHtmlEmail(date, weather, events) {
  const dateStr = Utilities.formatDate(date, Session.getScriptTimeZone(), "EEEE, d. MMMM yyyy");

  let weatherSection = weather ? `
    <div style="background-color: #f0f4f9; border-radius: 16px; padding: 20px; margin-bottom: 20px;">
      <h3 style="margin-top:0; color: #1e293b; font-size: 18px;">☀️ Wetter in ${LOCATION_NAME}</h3>
      <div style="font-size: 32px; font-weight: bold; color: #0f172a;">${weather.temp}°C</div>
      <div style="font-size: 16px; color: #475569; margin-top: 4px;">${weather.conditionText}</div>
      <hr style="border: none; border-top: 1px solid #cbd5e1; margin: 12px 0;" />
      <div style="font-size: 14px; color: #334155;">
        🌡️ <strong>Heute:</strong> ${weather.minTemp}°C bis ${weather.maxTemp}°C &nbsp;|&nbsp; 💧 <strong>Regenrisiko:</strong> ${weather.rainProb}%
      </div>
    </div>
  ` : '<div style="background-color: #fee2e2; padding: 16px; border-radius: 12px;">Wetterdaten konnten nicht geladen werden.</div>';

  let eventsListHtml = '';
  if (events.length === 0) {
    eventsListHtml = '<p style="color: #64748b; italic;">Keine Termine für heute im Kalender eingetragen.</p>';
  } else {
    eventsListHtml = '<ul style="list-style: none; padding-left: 0; margin: 0;">';
    events.forEach(event => {
      const timeDisplay = event.isAllDay ? '<span style="background: #e2e8f0; color: #334155; padding: 2px 8px; border-radius: 12px; font-size: 12px;">Ganztägig</span>'
                                         : `<strong style="color: #2563eb;">${event.startTime} – ${event.endTime}</strong>`;
      const locationDisplay = event.location ? `<div style="font-size: 12px; color: #64748b;">📍 ${event.location}</div>` : '';

      eventsListHtml += `
        <li style="padding: 10px 0; border-bottom: 1px solid #f1f5f9;">
          <div>${timeDisplay}</div>
          <div style="font-size: 16px; font-weight: 600; color: #0f172a; margin-top: 4px;">${event.title}</div>
          ${locationDisplay}
        </li>
      `;
    });
    eventsListHtml += '</ul>';
  }

  let scheduleSection = `
    <div style="background-color: #ffffff; border: 1px solid #e2e8f0; border-radius: 16px; padding: 20px;">
      <h3 style="margin-top:0; color: #1e293b; font-size: 18px;">📅 Deine Termine heute</h3>
      ${eventsListHtml}
    </div>
  `;

  return `
    <!DOCTYPE html>
    <html>
      <head>
        <meta charset="utf-8">
      </head>
      <body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #f8fafc; padding: 20px; color: #0f172a;">
        <div style="max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 24px; padding: 24px; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.1);">
          <h1 style="color: #0f172a; margin-top: 0; font-size: 24px;">Guten Morgen! 🌅</h1>
          <p style="color: #64748b; font-size: 14px; margin-bottom: 24px;">Hier ist dein persönliches MorgenBriefing für <strong>${dateStr}</strong>.</p>

          ${weatherSection}
          ${scheduleSection}

          <div style="margin-top: 32px; text-align: center; font-size: 12px; color: #94a3b8;">
            Gesendet von deinem MorgenBriefing Automation Service.
          </div>
        </div>
      </body>
    </html>
  `;
}

/**
 * Runs once to set up a daily time-driven trigger at 7:00 AM.
 */
function setupDailyTrigger() {
  // Clear any existing triggers for sendMorningBriefing
  const triggers = ScriptApp.getProjectTriggers();
  triggers.forEach(trigger => {
    if (trigger.getHandlerFunction() === 'sendMorningBriefing') {
      ScriptApp.deleteTrigger(trigger);
    }
  });

  // Create new daily trigger at 7 AM
  ScriptApp.newTrigger('sendMorningBriefing')
    .timeBased()
    .everyDays(1)
    .atHour(7)
    .create();

  Logger.log("Daily trigger created: sendMorningBriefing will run every day at 7:00 AM.");
}
