const API_URL = "http://localhost:8081/api/jobs";

export async function listJobs() {
  let response;
  try {
    response = await fetch(API_URL);
  } catch {
    throw new Error("Unable to connect to the RunForge jobs API.");
  }

  if (!response.ok) throw new Error("Unable to fetch jobs from the server.");
  const data = await response.json();
  return Array.isArray(data) ? data : data ? [data] : [];
}
