import axios from 'axios';

// API base URL comes from the REACT_APP_API_URL environment variable
// (set it in reactapp/.env.local locally and in Vercel → Settings → Environment Variables).
// Falls back to localhost:8080 only when the variable is missing.
const getBaseUrl = () => {
  let url = process.env.REACT_APP_API_URL || process.env.REACT_APP_API_BASE_URL;
  if (!url || typeof url !== 'string' || !url.trim()) {
    if (process.env.NODE_ENV === 'production') {
      console.error('REACT_APP_API_URL is not set for this build. Set it in Vercel and redeploy.');
    }
    url = 'http://localhost:8080';
  }
  url = url.trim().replace(/\/+$/, '');
  if (url.endsWith('/api')) {
    url = url.substring(0, url.length - 4);
  }
  return url;
};

const API_BASE_URL = getBaseUrl();

const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 60000, // 60 seconds timeout to accommodate Render free-tier cold-start wakeups
  headers: {
    'Content-Type': 'application/json',
  },
});

// Request interceptor to add authorization token if available
api.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token');
    if (token) {
      config.headers['Authorization'] = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// Response interceptor to handle network errors, timeouts, and gateway failures
api.interceptors.response.use(
  (response) => response,
  (error) => {
    // Saved session is expired/invalid (backend returns 401): clear it and send the user to log in again
    const requestUrl = error.config?.url || '';
    if (error.response?.status === 401 && localStorage.getItem('token') && !requestUrl.startsWith('/api/auth/')) {
      localStorage.removeItem('token');
      localStorage.removeItem('user');
      if (window.location.pathname !== '/login') {
        window.location.assign('/login');
      }
    }
    if (error.code === 'ECONNABORTED' || (error.message && error.message.toLowerCase().includes('timeout'))) {
      error.customMessage = 'Server request timed out. The backend service may be spinning up or temporarily unreachable. Please try again in a moment.';
    } else if (!error.response) {
      error.customMessage = 'Unable to connect to the healthcare backend. Please verify your connection or ensure the service is running.';
    } else if (error.response.status === 502 || error.response.status === 503 || error.response.status === 504) {
      error.customMessage = 'Healthcare backend is currently starting up or temporarily unavailable. Please try again shortly.';
    }
    return Promise.reject(error);
  }
);

export const authAPI = {
  login: async (identifier, password) => {
    // POST /api/auth/login returns JWT token string directly
    const strId = typeof identifier === 'string' ? identifier.trim() : String(identifier);
    const payload = { email: strId, password };
    if (/^\d+$/.test(strId)) {
      payload.userId = Number(strId);
    }
    const response = await api.post('/api/auth/login', payload);
    return response.data;
  },
  register: async (userData) => {
    // POST /api/auth/register
    const response = await api.post('/api/auth/register', userData);
    return response.data;
  }
};

export const departmentAPI = {
  create: async (departmentData) => {
    const response = await api.post('/api/departments', departmentData);
    return response.data;
  },
  getAll: async () => {
    const response = await api.get('/api/departments');
    return response.data;
  }
};

export const patientAPI = {
  create: async (patientData) => {
    const response = await api.post('/api/patients', patientData);
    return response.data;
  },
  getAll: async () => {
    const response = await api.get('/api/patients');
    return response.data;
  },
  getById: async (id) => {
    const response = await api.get(`/api/patients/${id}`);
    return response.data;
  },
  getMe: async () => {
    const response = await api.get('/api/patients/me');
    return response.data;
  }
};

export const doctorAPI = {
  create: async (doctorData) => {
    const response = await api.post('/api/doctors', doctorData);
    return response.data;
  },
  getAll: async () => {
    const response = await api.get('/api/doctors');
    return response.data;
  },
  getById: async (id) => {
    const response = await api.get(`/api/doctors/${id}`);
    return response.data;
  },
  getMe: async () => {
    const response = await api.get('/api/doctors/me');
    return response.data;
  },
  searchBySpecialization: async (specialization) => {
    const response = await api.get(`/api/doctors/search`, {
      params: { specialization }
    });
    return response.data;
  },
  getAvailableSlots: async (doctorId, date) => {
    const response = await api.get(`/api/doctors/${doctorId}/available-slots`, {
      params: { date }
    });
    return response.data;
  }
};


export const appointmentAPI = {
  book: async (appointmentData) => {
    const response = await api.post('/api/appointments', appointmentData);
    return response.data;
  },
  getAll: async () => {
    const response = await api.get('/api/appointments');
    return response.data;
  },
  getByPatient: async (patientId) => {
    const response = await api.get(`/api/appointments/patient/${patientId}`);
    return response.data;
  },
  getByDoctor: async (doctorId) => {
    const response = await api.get(`/api/appointments/doctor/${doctorId}`);
    return response.data;
  },
  getMyDoctorAppointments: async () => {
    const response = await api.get('/api/appointments/doctor/me');
    return response.data;
  },
  getMyPatientAppointments: async () => {
    const response = await api.get('/api/appointments/patient/me');
    return response.data;
  },
  // Update status with fallback handling for PATCH status
  updateStatus: async (appointmentId, status) => {
    try {
      // 1. Try spec-defined PATCH request first
      const response = await api.patch(`/api/appointments/${appointmentId}/status`, { status });
      return response.data;
    } catch (error) {
      // 2. Fall back to backend PUT endpoints if PATCH status returns 404/405 (Not Found / Method Not Allowed)
      if (error.response && (error.response.status === 404 || error.response.status === 405)) {
        console.warn(`PATCH status endpoint not available. Falling back to PUT mapping for status: ${status}`);
        
        let response;
        if (status === 'APPROVED' || status === 'CONFIRMED') {
          response = await api.put(`/api/appointments/${appointmentId}/confirm`);
        } else if (status === 'REJECTED' || status === 'CANCELLED') {
          response = await api.put(`/api/appointments/${appointmentId}/cancel`);
        } else if (status === 'COMPLETED') {
          response = await api.put(`/api/appointments/${appointmentId}/complete`);
        } else if (status === 'NO_SHOW' || status === 'NO-SHOW') {
          response = await api.put(`/api/appointments/${appointmentId}/no-show`);
        } else {
          throw new Error(`Unsupported fallback status: ${status}`);
        }
        return response.data;
      }
      // Re-throw if it's another error (e.g., validation, 403 Forbidden, 500 Server Error)
      throw error;
    }
  },
  markNoShow: async (appointmentId, reason) => {
    const response = await api.put(`/api/appointments/${appointmentId}/no-show`, { reason });
    return response.data;
  },
  getNoShowCount: async (params = {}) => {
    const response = await api.get('/api/appointments/no-show/count', { params });
    return response.data;
  },
  confirmAll: async (doctorId) => {
    try {
      const response = doctorId
        ? await api.put(`/api/appointments/doctor/${doctorId}/confirm-all`)
        : await api.put(`/api/appointments/doctor/me/confirm-all`);
      return response.data;
    } catch (error) {
      // Fallback: If confirm-all endpoint fails, caller will fall back to individual updates
      throw error;
    }
  },
  confirmAllMy: async () => {
    const response = await api.put('/api/appointments/doctor/me/confirm-all');
    return response.data;
  },
  setFollowUp: async (appointmentId, followUpData) => {
    const response = await api.put(`/api/appointments/${appointmentId}/follow-up`, followUpData);
    return response.data;
  },
  getFollowUp: async (appointmentId) => {
    const response = await api.get(`/api/appointments/${appointmentId}/follow-up`);
    return response.data;
  }
};

export const prescriptionAPI = {
  create: async (prescriptionData) => {
    const response = await api.post('/api/prescriptions', prescriptionData);
    return response.data;
  },
  getById: async (id) => {
    const response = await api.get(`/api/prescriptions/${id}`);
    return response.data;
  },
  getByAppointment: async (appointmentId) => {
    const response = await api.get(`/api/prescriptions/appointment/${appointmentId}`);
    return response.data;
  },
  getByPatient: async (patientId) => {
    const response = await api.get(`/api/prescriptions/patient/${patientId}`);
    return response.data;
  },
  getMyPatientPrescriptions: async () => {
    const response = await api.get('/api/prescriptions/patient/me');
    return response.data;
  },
  getByDoctor: async (doctorId) => {
    const response = await api.get(`/api/prescriptions/doctor/${doctorId}`);
    return response.data;
  },
  getMyDoctorPrescriptions: async () => {
    const response = await api.get('/api/prescriptions/doctor/me');
    return response.data;
  },
  getAll: async () => {
    const response = await api.get('/api/prescriptions');
    return response.data;
  },
  setFollowUp: async (prescriptionId, followUpData) => {
    const response = await api.put(`/api/prescriptions/${prescriptionId}/follow-up`, followUpData);
    return response.data;
  },
  downloadPdf: async (prescriptionId) => {
    const response = await api.get(`/api/prescriptions/${prescriptionId}/pdf`, {
      responseType: 'blob'
    });
    const blob = new Blob([response.data], { type: 'application/pdf' });
    const url = window.URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', `prescription_${prescriptionId}.pdf`);
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
    return true;
  },
  sendWhatsApp: async (prescriptionId) => {
    const response = await api.post(`/api/prescriptions/${prescriptionId}/send-whatsapp`);
    return response.data;
  }
};

export const notificationAPI = {
  getMyNotifications: async () => {
    const response = await api.get('/api/notifications/me');
    return response.data;
  },
  getMyUnreadCount: async () => {
    const response = await api.get('/api/notifications/me/unread-count');
    return response.data;
  },
  markAllMyAsRead: async () => {
    const response = await api.put('/api/notifications/me/read-all');
    return response.data;
  },
  getByPatient: async (patientId) => {
    const response = await api.get(`/api/notifications/patient/${patientId}`);
    return response.data;
  },
  getUnreadCount: async (patientId) => {
    const response = await api.get(`/api/notifications/patient/${patientId}/unread-count`);
    return response.data;
  },
  markAsRead: async (id) => {
    const response = await api.put(`/api/notifications/${id}/read`);
    return response.data;
  },
  markAllAsRead: async (patientId) => {
    const response = await api.put(`/api/notifications/patient/${patientId}/read-all`);
    return response.data;
  }
};

export const chatbotAPI = {
  sendMessage: async (chatRequest) => {
    const response = await api.post('/api/chatbot/message', chatRequest);
    return response.data;
  }
};

export const waitlistAPI = {
  join: async (waitlistData) => {
    const response = await api.post('/api/waitlist', waitlistData);
    return response.data;
  },
  getMyWaitlist: async () => {
    const response = await api.get('/api/waitlist/my');
    return response.data;
  },
  cancel: async (id) => {
    const response = await api.delete(`/api/waitlist/${id}`);
    return response.data;
  },
  confirmSlot: async (id) => {
    const response = await api.post(`/api/waitlist/${id}/confirm`);
    return response.data;
  },
  getByDoctor: async (doctorId) => {
    const response = await api.get(`/api/doctors/${doctorId}/waitlist`);
    return response.data;
  }
};

export default api;


