const API_BASE_URL = "http://localhost:8081/api/schedules";

async function request(path = "", options = {}) {
  let response;
  try {
    response = await fetch(`${API_BASE_URL}${path}`, {
      ...options,
      headers: {
        ...(options.body ? { "Content-Type": "application/json" } : {}),
        ...options.headers,
      },
    });
  } catch {
    throw new Error("Unable to connect to the RunForge scheduler API.");
  }

  if (!response.ok) {
    let message = `Scheduler request failed (${response.status}).`;
    try {
      const body = await response.json();
      message = body.detail || body.message || body.error || message;
    } catch {
      const body = await response.text().catch(() => "");
      if (body) message = body;
    }
    throw new Error(message);
  }

  if (response.status === 204) return null;
  return response.json();
}

export const listSchedules = () => request();
export const getSchedule = id => request(`/${encodeURIComponent(id)}`);
export const createSchedule = schedule => request("", { method: "POST", body: JSON.stringify(schedule) });
export const updateSchedule = (id, schedule) => request(`/${encodeURIComponent(id)}`, { method: "PUT", body: JSON.stringify(schedule) });
export const disableSchedule = id => request(`/${encodeURIComponent(id)}`, { method: "DELETE" });
export const pauseSchedule = id => request(`/${encodeURIComponent(id)}/pause`, { method: "POST" });
export const resumeSchedule = id => request(`/${encodeURIComponent(id)}/resume`, { method: "POST" });
export const getScheduleRuns = (id, page = 0, size = 20) => request(`/${encodeURIComponent(id)}/runs?page=${page}&size=${size}`);
export const getLinkedJob = id => fetch(`http://localhost:8081/api/jobs/${encodeURIComponent(id)}`).then(async response => {
  if (!response.ok) throw new Error(`Unable to fetch linked job (${response.status}).`);
  return response.json();
});
