/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// In development the React app runs on port 5173 and the Spring Boot API on 8080.
// The proxy forwards /api calls to Spring Boot so the browser only talks to one origin.
// In Docker, Spring Boot serves the built React files itself, so no proxy is needed.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'node',
  },
})
