import { useState } from "react";
import {
  X,
  FileText,
  FileDown,
  Sparkles,
  Download,
  CheckCircle2,
  Palette,
} from "lucide-react";

const API_URL = "http://localhost:8081/api/documents/generate";

const templateOptions = {
  REPORT: [
    { value: "MODERN_BUSINESS", label: "Modern Business" },
    { value: "CORPORATE_REPORT", label: "Corporate Report" },
    { value: "MINIMAL_REPORT", label: "Minimal Report" },
  ],
  RESUME: [
    { value: "ATS_CLASSIC", label: "ATS Classic" },
    { value: "MODERN_PROFESSIONAL", label: "Modern Professional" },
    { value: "EXECUTIVE", label: "Executive" },
  ],
  LETTER: [
    { value: "FORMAL_LETTER", label: "Formal Business Letter" },
    { value: "EMAIL_STYLE", label: "Email Style" },
  ],
  PROPOSAL: [
    { value: "CORPORATE_PROPOSAL", label: "Corporate Proposal" },
    { value: "MODERN_CREATIVE", label: "Modern Creative" },
    { value: "STARTUP_PITCH", label: "Startup Pitch" },
  ],
  "MEETING NOTES": [
    { value: "PROFESSIONAL_MINUTES", label: "Professional Minutes" },
    { value: "ACTION_TRACKER", label: "Action Tracker" },
  ],
  OTHER: [
    { value: "MINIMAL", label: "Minimal" },
    { value: "PROFESSIONAL", label: "Professional" },
  ],
};

const documentFields = {
  RESUME: [
    { name: "fullName", label: "Full name", placeholder: "Your full name" },
    { name: "email", label: "Email", placeholder: "you@example.com" },
    { name: "phone", label: "Phone number", placeholder: "Your phone number" },
    { name: "location", label: "Location", placeholder: "City, Country" },
    { name: "linkedin", label: "LinkedIn URL", placeholder: "https://linkedin.com/in/..." },
    { name: "github", label: "GitHub / Portfolio URL", placeholder: "https://github.com/..." },
    { name: "professionalSummary", label: "Professional summary", placeholder: "Your career objective or professional summary...", multiline: true },
    { name: "skills", label: "Technical and professional skills", placeholder: "Java, Python, React, SQL...", multiline: true },
    { name: "experience", label: "Work experience", placeholder: "Company, role, dates, responsibilities and achievements. Leave blank if you have no experience.", multiline: true },
    { name: "projects", label: "Projects", placeholder: "Project names, technologies, features and your contributions...", multiline: true },
    { name: "education", label: "Education", placeholder: "Degree, institution, location, dates, grades...", multiline: true },
    { name: "certifications", label: "Certifications and achievements", placeholder: "Certifications, awards and achievements...", multiline: true },
  ],

  REPORT: [
    { name: "organization", label: "Organization / Company", placeholder: "Organization name" },
    { name: "topic", label: "Report topic", placeholder: "Digital Transformation Strategy 2027" },
    { name: "purpose", label: "Purpose and objectives", placeholder: "What should this report explain or achieve?", multiline: true },
    { name: "audience", label: "Target audience", placeholder: "Management, clients, academic evaluators..." },
    { name: "keyInformation", label: "Key information and findings", placeholder: "Provide facts, challenges, data, observations and important points...", multiline: true },
    { name: "recommendations", label: "Recommendations / expected outcomes", placeholder: "What recommendations or outcomes should be covered?", multiline: true },
    { name: "references", label: "References / sources", placeholder: "Provide source names or URLs if applicable...", multiline: true },
  ],

  LETTER: [
    { name: "senderName", label: "Sender name", placeholder: "Your full name" },
    { name: "senderAddress", label: "Sender address", placeholder: "Your address", multiline: true },
    { name: "senderEmail", label: "Sender email / phone", placeholder: "Email or phone number" },
    { name: "recipientName", label: "Recipient name", placeholder: "Recipient's name" },
    { name: "recipientDesignation", label: "Recipient designation", placeholder: "Manager / HR / Principal..." },
    { name: "recipientAddress", label: "Recipient address", placeholder: "Company or recipient address", multiline: true },
    { name: "letterDate", label: "Letter date", placeholder: "14 November 2026" },
    { name: "subject", label: "Subject", placeholder: "Request for..." },
    { name: "purpose", label: "Purpose and details of the letter", placeholder: "Explain why you are writing and what you want to communicate...", multiline: true },
    { name: "closingName", label: "Name for signature", placeholder: "Your name" },
  ],

  PROPOSAL: [
    { name: "client", label: "Client / Organization", placeholder: "Client or organization name" },
    { name: "project", label: "Project title", placeholder: "Project name" },
    { name: "problem", label: "Problem / opportunity", placeholder: "Describe the problem or opportunity...", multiline: true },
    { name: "objectives", label: "Objectives", placeholder: "What should the project achieve?", multiline: true },
    { name: "scope", label: "Scope and deliverables", placeholder: "Describe the work and deliverables...", multiline: true },
    { name: "methodology", label: "Proposed solution / methodology", placeholder: "Explain your approach...", multiline: true },
    { name: "timeline", label: "Timeline", placeholder: "Milestones and expected dates..." },
    { name: "budget", label: "Budget / resources", placeholder: "Budget and required resources, if known..." },
  ],

  "MEETING NOTES": [
    { name: "meetingTitle", label: "Meeting title", placeholder: "Weekly project meeting" },
    { name: "meetingDate", label: "Meeting date and time", placeholder: "Date and time" },
    { name: "attendees", label: "Attendees", placeholder: "Names and roles...", multiline: true },
    { name: "agenda", label: "Agenda", placeholder: "Topics planned for discussion...", multiline: true },
    { name: "discussion", label: "Discussion points", placeholder: "What was discussed?", multiline: true },
    { name: "decisions", label: "Decisions", placeholder: "Decisions made during the meeting...", multiline: true },
    { name: "actionItems", label: "Action items, owners and deadlines", placeholder: "Task — owner — deadline...", multiline: true },
  ],

  OTHER: [
    { name: "purpose", label: "Purpose", placeholder: "What is this document for?", multiline: true },
    { name: "content", label: "Main content", placeholder: "Provide the information to include...", multiline: true },
    { name: "audience", label: "Target audience", placeholder: "Who will read this document?" },
  ],
};

const emptyForm = {
  title: "",
  documentType: "REPORT",
  template: "MODERN_BUSINESS",
  description: "",
  tone: "Professional",
  additionalInstructions: "",
  details: {},
};

export default function DocumentTaskForm({ onClose, onTaskCreated }) {
  const [formData, setFormData] = useState(emptyForm);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  const inputClass =
    "w-full rounded-lg border border-white/10 bg-[#0e1019] px-4 py-3 text-sm text-white outline-none focus:border-indigo-500 placeholder:text-gray-600";

  const handleChange = (event) => {
    const { name, value } = event.target;

    setFormData((previous) => ({
      ...previous,
      [name]: value,
      ...(name === "documentType"
        ? {
            template: templateOptions[value][0].value,
            details: {},
            description: "",
          }
        : {}),
    }));

    setError("");
    setSuccess("");
  };

  const handleDetailChange = (name, value) => {
    setFormData((previous) => ({
      ...previous,
      details: {
        ...previous.details,
        [name]: value,
      },
    }));
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    setLoading(true);
    setError("");
    setSuccess("");

    try {
      const response = await fetch(API_URL, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
        },
        body: JSON.stringify(formData),
      });

      if (!response.ok) {
        const errorText = await response.text();
        throw new Error(errorText || "Unable to generate document.");
      }

      const blob = await response.blob();

      if (!blob.size) {
        throw new Error("Generated document is empty.");
      }

      const disposition = response.headers.get("Content-Disposition");
      const filenameMatch = disposition?.match(/filename="?([^";]+)"?/i);

      const filename =
        filenameMatch?.[1] ||
        `${formData.title.replace(/[^a-zA-Z0-9-_]/g, "_")}.docx`;

      const downloadUrl = window.URL.createObjectURL(blob);
const link = document.createElement("a");

link.href = downloadUrl;
link.download = filename;

document.body.appendChild(link);
link.click();
link.remove();

// Give the browser time to start the download
setTimeout(() => {
  window.URL.revokeObjectURL(downloadUrl);
}, 1000);

setSuccess(
  "Your professional Word document has been generated and downloaded."
);

if (onTaskCreated) {
  await onTaskCreated();
}
    } catch (err) {
      setError(err.message || "Unable to generate document.");
    } finally {
      setLoading(false);
    }
  };

  const fields = documentFields[formData.documentType] || [];

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 overflow-y-auto">
      <div className="my-5 max-h-[92vh] w-full max-w-2xl overflow-y-auto rounded-2xl border border-white/10 bg-[#151722] p-6 shadow-2xl">

        <div className="mb-6 flex items-start justify-between">
          <div>
            <div className="mb-2 flex items-center gap-2 text-indigo-400">
              <FileText size={18} />
              <span className="text-sm font-medium">RunForge AI Document Generator</span>
            </div>

            <h2 className="text-xl font-semibold text-white">
              Create a professional document
            </h2>

            <p className="mt-1 text-sm text-gray-400">
              Enter the relevant information. RunForge will structure and format the Word document.
            </p>
          </div>

          <button
            onClick={onClose}
            type="button"
            className="rounded-lg p-2 text-gray-400 hover:bg-white/10 hover:text-white"
          >
            <X size={20} />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="space-y-5">

          <div>
            <label className="mb-2 block text-sm text-gray-300">
              Document type
            </label>

            <select
              name="documentType"
              value={formData.documentType}
              onChange={handleChange}
              className={inputClass}
            >
              <option value="REPORT">Business Report</option>
              <option value="RESUME">Professional Resume</option>
              <option value="LETTER">Formal Letter</option>
              <option value="PROPOSAL">Project Proposal</option>
              <option value="MEETING NOTES">Meeting Notes</option>
              <option value="OTHER">Other Document</option>
            </select>
          </div>

          <div>
            <label className="mb-2 block text-sm text-gray-300">
              Document title
            </label>

            <input
              name="title"
              value={formData.title}
              onChange={handleChange}
              placeholder="Enter document title"
              required
              maxLength={150}
              className={inputClass}
            />
          </div>

          <div>
            <label className="mb-2 flex items-center gap-2 text-sm text-gray-300">
              <Palette size={15} className="text-indigo-400" />
              Document design
            </label>

            <select
              name="template"
              value={formData.template}
              onChange={handleChange}
              className={inputClass}
            >
              {templateOptions[formData.documentType].map((item) => (
                <option key={item.value} value={item.value}>
                  {item.label}
                </option>
              ))}
            </select>
          </div>

          <div className="rounded-xl border border-indigo-500/20 bg-indigo-500/5 p-4">
            <h3 className="mb-1 font-semibold text-white">
              {formData.documentType === "RESUME"
                ? "Your resume information"
                : formData.documentType === "REPORT"
                ? "Report information"
                : formData.documentType === "LETTER"
                ? "Letter information"
                : formData.documentType === "PROPOSAL"
                ? "Proposal information"
                : formData.documentType === "MEETING NOTES"
                ? "Meeting information"
                : "Document information"}
            </h3>

            <p className="mb-4 text-xs text-gray-400">
              Fill in the information you want included. Leave optional fields blank if they do not apply.
            </p>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              {fields.map((field) => (
                <div
                  key={field.name}
                  className={field.multiline ? "sm:col-span-2" : ""}
                >
                  <label className="mb-2 block text-sm text-gray-300">
                    {field.label}
                  </label>

                  {field.multiline ? (
                    <textarea
                      value={formData.details[field.name] || ""}
                      onChange={(e) =>
                        handleDetailChange(field.name, e.target.value)
                      }
                      placeholder={field.placeholder}
                      rows={3}
                      className={`${inputClass} resize-y`}
                    />
                  ) : (
                    <input
                      value={formData.details[field.name] || ""}
                      onChange={(e) =>
                        handleDetailChange(field.name, e.target.value)
                      }
                      placeholder={field.placeholder}
                      className={inputClass}
                    />
                  )}
                </div>
              ))}
            </div>
          </div>

          <div>
            <label className="mb-2 block text-sm text-gray-300">
              Additional context or requirements
            </label>

            <textarea
              name="description"
              value={formData.description}
              onChange={handleChange}
              placeholder="Add any other context that will help generate the document..."
              rows={3}
              maxLength={3000}
              className={`${inputClass} resize-y`}
            />
          </div>

          <div>
            <label className="mb-2 block text-sm text-gray-300">
              Writing tone
            </label>

            <select
              name="tone"
              value={formData.tone}
              onChange={handleChange}
              className={inputClass}
            >
              <option value="Professional">Professional</option>
              <option value="Formal">Formal</option>
              <option value="Academic">Academic</option>
              <option value="Simple and Clear">Simple and Clear</option>
              <option value="Creative">Creative</option>
            </select>
          </div>

          <div>
            <label className="mb-2 block text-sm text-gray-300">
              Additional instructions (optional)
            </label>

            <textarea
              name="additionalInstructions"
              value={formData.additionalInstructions}
              onChange={handleChange}
              placeholder="For example: Keep the resume to one page, include a table of findings, or use a concise style..."
              rows={3}
              maxLength={2000}
              className={`${inputClass} resize-y`}
            />
          </div>

          {error && (
            <div className="rounded-lg border border-red-500/20 bg-red-500/10 p-3 text-sm text-red-400">
              {error}
            </div>
          )}

          {success && (
            <div className="flex items-start gap-2 rounded-lg border border-green-500/20 bg-green-500/10 p-3 text-sm text-green-400">
              <CheckCircle2 size={19} className="shrink-0" />
              {success}
            </div>
          )}

          <div className="flex justify-end gap-3 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-white/10 px-4 py-2.5 text-sm text-gray-300 hover:bg-white/5"
            >
              Cancel
            </button>

            <button
              type="submit"
              disabled={loading}
              className="flex items-center gap-2 rounded-lg bg-indigo-600 px-5 py-2.5 text-sm font-medium text-white hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {loading ? (
                <>
                  <Sparkles size={16} className="animate-pulse" />
                  Generating...
                </>
              ) : (
                <>
                  <FileDown size={16} />
                  Generate Document
                </>
              )}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}